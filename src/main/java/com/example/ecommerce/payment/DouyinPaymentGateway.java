package com.example.ecommerce.payment;

import com.example.ecommerce.payment.PaymentGatewayProperties.Douyin;
import com.fasterxml.jackson.databind.JsonNode;

import java.net.URLEncoder;
import java.security.PrivateKey;
import java.security.PublicKey;
import java.time.OffsetDateTime;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 抖音支付普通商户 H5 实现。参考：
 * https://pay.douyinpay.com/wiki/639fd48f17c2f3021d237f61/63f444f0b7d2f20202eaa928
 */
public class DouyinPaymentGateway implements PaymentGateway {
    public static final String PROVIDER = "DOUYIN";

    private final Douyin config;
    private final byte[] encryptKey;
    private final PublicKey platformPublicKey;
    private final V3HttpTransport transport;

    public DouyinPaymentGateway(Douyin config, PrivateKey privateKey, PublicKey publicKey, byte[] encryptKey) {
        this(config, publicKey, encryptKey, new V3HttpTransport(config.getGateway(), config.getMchId(),
                config.getMerchantSerialNo(), privateKey, publicKey, "DOUYINPAY-RSA",
                config.getPlatformSerialNo()));
    }

    DouyinPaymentGateway(Douyin config, PublicKey publicKey, byte[] encryptKey, V3HttpTransport transport) {
        this.config = config;
        this.platformPublicKey = publicKey;
        this.encryptKey = encryptKey.clone();
        this.transport = transport;
    }

    @Override
    public String provider() { return PROVIDER; }

    @Override
    public String appId() { return config.getAppId(); }

    @Override
    public String mchId() { return config.getMchId(); }

    @Override
    public PaymentLaunchResult launch(PaymentLaunchCommand command) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("appid", appId());
        body.put("mchid", mchId());
        body.put("description", truncate(command.getSubject(), 127));
        body.put("out_trade_no", command.getPaymentNo());
        body.put("notify_url", command.getNotifyUrl());
        body.put("time_expire", paymentExpireTime(command));
        body.put("amount", amountBody(PaymentAmounts.toFen(command.getAmount())));

        Map<String, Object> scene = new LinkedHashMap<>();
        scene.put("payer_client_ip", validClientIp(command.getClientIp()));
        Map<String, Object> h5 = new LinkedHashMap<>();
        h5.put("type", PaymentKeys.isNotBlank(config.getH5Type()) ? config.getH5Type() : "Wap");
        if (PaymentKeys.isNotBlank(config.getH5AppName())) {
            h5.put("app_name", config.getH5AppName());
        }
        // 只使用商户显式配置的 H5 域名，避免把内网/localhost 请求地址提交给抖音。
        if (PaymentKeys.isNotBlank(config.getH5AppUrl())) {
            h5.put("app_url", config.getH5AppUrl());
        }
        scene.put("h5_info", h5);
        body.put("scene_info", scene);

        JsonNode response = transport.post("/v1/trade/transactions/h5", body);
        String h5Url = response.path("h5_url").asText(null);
        if (!PaymentKeys.isNotBlank(h5Url)) {
            throw new ChannelHttpException("抖音下单响应缺少 h5_url", null);
        }
        if (PaymentKeys.isNotBlank(config.getH5AppUrl())
                && PaymentKeys.isNotBlank(command.getReturnUrl())) {
            try {
                h5Url = h5Url + (h5Url.contains("?") ? "&" : "?")
                        + "return_url=" + URLEncoder.encode(command.getReturnUrl(), "UTF-8");
            } catch (java.io.UnsupportedEncodingException ex) {
                throw new IllegalStateException("回跳地址编码失败", ex);
            }
        }
        return new PaymentLaunchResult(h5Url, null);
    }

    @Override
    public PaymentQueryResult query(String paymentNo) {
        try {
            String path = "/v1/trade/transactions/out-trade-no/" + paymentNo + "?mchid=" + mchId();
            JsonNode response = transport.get(path);
            return new PaymentQueryResult(text(response, "transaction_id"), text(response, "trade_state"),
                    amountTotal(response.path("amount"), "total"), text(response, "out_trade_no"),
                    text(response, "appid"), text(response, "mchid"));
        } catch (ChannelApiException ex) {
            // 尚未在抖音侧创建订单时返回 ORDER_NOT_EXIST，按未支付处理，避免支付前查单报 500。
            if (ex.getHttpStatus() == 404 && "ORDER_NOT_EXIST".equals(ex.getCode())) {
                return new PaymentQueryResult(null, "NOTPAY", null);
            }
            throw ex;
        }
    }

    @Override
    public RefundResult refund(RefundCommand command) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("out_trade_no", command.getPaymentNo());
        body.put("out_refund_no", command.getRefundNo());
        body.put("reason", truncate(command.getReason(), 80));
        if (PaymentKeys.isNotBlank(config.getNotifyUrl())) {
            body.put("notify_url", config.getNotifyUrl());
        }
        Map<String, Object> amount = new LinkedHashMap<>();
        amount.put("refund", PaymentAmounts.toFen(command.getAmount()));
        amount.put("total", PaymentAmounts.toFen(command.getTotalAmount()));
        amount.put("currency", "CNY");
        body.put("amount", amount);
        try {
            JsonNode response = transport.post("/v1/trade/refund/domestic/refunds", body);
            String status = text(response, "status");
            String refundId = text(response, "refund_id");
            if ("SUCCESS".equals(status)) {
                return RefundResult.success(refundId);
            }
            if ("PROCESSING".equals(status)) {
                return RefundResult.unknown("抖音退款处理中");
            }
            if (isDefiniteRejection(text(response, "code"))) {
                return RefundResult.failure(text(response, "message"));
            }
            return RefundResult.unknown("抖音退款状态未确认: " + status);
        } catch (ChannelApiException ex) {
            if (isDefiniteRejection(ex.getCode())) {
                return RefundResult.failure(ex.getMessage());
            }
            return RefundResult.unknown("抖音退款未确认: " + ex.getCode());
        }
    }

    @Override
    public RefundQueryResult queryRefund(String paymentNo, String refundNo) {
        try {
            String path = "/v1/trade/refund/domestic/refunds/" + refundNo + "?mchid=" + mchId();
            JsonNode response = transport.get(path);
            String status = text(response, "status");
            String normalized = "SUCCESS".equals(status) ? "REFUND_SUCCESS" : status;
            return RefundQueryResult.queried(normalized,
                    amountTotal(response.path("amount"), "refund"), text(response, "refund_id"));
        } catch (ChannelApiException ex) {
            return RefundQueryResult.failure(ex.getMessage());
        }
    }

    @Override
    public ChannelNotification parseNotification(PaymentNotification notification) {
        V3NotificationVerifier.VerifiedNotification verified = V3NotificationVerifier.verifyAndDecrypt(
                notification, "Douyinpay", platformPublicKey, config.getPlatformSerialNo(), encryptKey);
        JsonNode data = verified.getData();
        String eventType = verified.getEventType();
        if (eventType != null && eventType.contains("REFUND")) {
            return ChannelNotification.refund(text(data, "out_trade_no"), text(data, "out_refund_no"),
                    text(data, "appid"), text(data, "mchid"), text(data, "transaction_id"),
                    text(data, "refund_id"), text(data, "status"),
                    amountTotal(data.path("amount"), "refund"), verified.getEventId());
        }
        if (eventType != null && eventType.contains("TRANSACTION")) {
            return ChannelNotification.payment(text(data, "out_trade_no"), text(data, "appid"),
                    text(data, "mchid"), text(data, "transaction_id"), text(data, "trade_state"),
                    amountTotal(data.path("amount"), "total"), verified.getEventId());
        }
        return ChannelNotification.ignored(verified.getEventId());
    }

    private String paymentExpireTime(PaymentLaunchCommand command) {
        java.util.Date expire = command.getExpireTime();
        OffsetDateTime time = expire == null
                ? OffsetDateTime.now().plusMinutes(command.getTimeoutMinutes())
                : expire.toInstant().atZone(java.time.ZoneId.systemDefault()).toOffsetDateTime();
        return time.format(DateTimeFormatter.ISO_OFFSET_DATE_TIME);
    }

    private Map<String, Object> amountBody(long fen) {
        Map<String, Object> amount = new LinkedHashMap<>();
        amount.put("total", fen);
        amount.put("currency", "CNY");
        return amount;
    }

    private String amountTotal(JsonNode amount, String field) {
        if (amount == null || !amount.has(field) || amount.get(field).isNull()) {
            return null;
        }
        if (!amount.get(field).isIntegralNumber()) {
            throw new ChannelHttpException("抖音金额字段不是整数分", null);
        }
        return PaymentAmounts.fromFen(amount.get(field).asLong());
    }

    private boolean isDefiniteRejection(String code) {
        return "PARAM_ERROR".equals(code) || "INVALID_REQUEST".equals(code)
                || "ORDER_NOT_EXIST".equals(code) || "TRADE_STATUS_ERROR".equals(code)
                || "REFUND_NOT_EXIST".equals(code);
    }

    private String validClientIp(String ip) {
        if (!PaymentKeys.isNotBlank(ip)) {
            return "127.0.0.1";
        }
        int percent = ip.indexOf('%');
        return percent >= 0 ? ip.substring(0, percent) : ip;
    }

    private String text(JsonNode node, String field) {
        return node != null && node.has(field) && !node.get(field).isNull()
                ? node.get(field).asText() : null;
    }

    private String truncate(String value, int max) {
        if (value == null) {
            return "订单支付";
        }
        return value.length() <= max ? value : value.substring(0, max);
    }
}
