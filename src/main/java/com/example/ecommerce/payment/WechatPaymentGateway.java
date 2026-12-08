package com.example.ecommerce.payment;

import com.example.ecommerce.payment.PaymentGatewayProperties.Wechat;
import com.fasterxml.jackson.databind.JsonNode;

import java.security.PrivateKey;
import java.security.PublicKey;
import java.time.OffsetDateTime;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 微信支付 V3 普通商户 H5 实现。参考：
 * https://pay.weixin.qq.com/doc/v3/merchant/4012525153（H5 下单）
 */
public class WechatPaymentGateway implements PaymentGateway {
    public static final String PROVIDER = "WECHAT";
    private static final String SUCCESS = "SUCCESS";

    private final Wechat config;
    private final byte[] apiV3Key;
    private final PublicKey platformPublicKey;
    private final V3HttpTransport transport;

    public WechatPaymentGateway(Wechat config, PrivateKey privateKey, PublicKey publicKey, byte[] apiV3Key) {
        this(config, publicKey, apiV3Key, new V3HttpTransport(config.getGateway(), config.getMchId(),
                config.getMerchantSerialNo(), privateKey, publicKey, "WECHATPAY2-SHA256-RSA2048",
                platformSerial(config)));
    }

    /** 测试可注入指向本地假 HTTP 服务的 transport。 */
    WechatPaymentGateway(Wechat config, PublicKey publicKey, byte[] apiV3Key, V3HttpTransport transport) {
        this.config = config;
        this.platformPublicKey = publicKey;
        this.apiV3Key = apiV3Key.clone();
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
        // 只使用商户显式配置的 H5 域名，避免把内网/localhost 请求地址提交给微信。
        if (PaymentKeys.isNotBlank(config.getH5AppUrl())) {
            h5.put("app_url", config.getH5AppUrl());
        }
        scene.put("h5_info", h5);
        body.put("scene_info", scene);

        JsonNode response = transport.post("/v3/pay/transactions/h5", body);
        String h5Url = response.path("h5_url").asText(null);
        if (!PaymentKeys.isNotBlank(h5Url)) {
            throw new ChannelHttpException("微信下单响应缺少 h5_url", null);
        }
        if (PaymentKeys.isNotBlank(command.getReturnUrl())) {
            h5Url = appendQueryParameter(h5Url, "redirect_url", command.getReturnUrl());
        }
        return new PaymentLaunchResult(h5Url, null);
    }

    @Override
    public PaymentQueryResult query(String paymentNo) {
        try {
            String path = "/v3/pay/transactions/out-trade-no/" + paymentNo + "?mchid=" + mchId();
            JsonNode response = transport.get(path);
            return new PaymentQueryResult(text(response, "transaction_id"), text(response, "trade_state"),
                    amountTotal(response.path("amount"), "total"), text(response, "out_trade_no"),
                    text(response, "appid"), text(response, "mchid"));
        } catch (ChannelApiException ex) {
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
            JsonNode response = transport.post("/v3/refund/domestic/refunds", body);
            String status = text(response, "status");
            String refundNo = text(response, "refund_id");
            if (SUCCESS.equals(status)) {
                return RefundResult.success(refundNo);
            }
            if ("PROCESSING".equals(status)) {
                return RefundResult.unknown("微信退款处理中");
            }
            if (isDefiniteRefundRejection(response)) {
                return RefundResult.failure(text(response, "message"));
            }
            return RefundResult.unknown("微信退款状态未确认: " + status);
        } catch (ChannelApiException ex) {
            if (isDefiniteRefundRejection(ex.getCode())) {
                return RefundResult.failure(ex.getMessage());
            }
            return RefundResult.unknown("微信退款未确认: " + ex.getCode());
        }
    }

    @Override
    public RefundQueryResult queryRefund(String paymentNo, String refundNo) {
        try {
            JsonNode response = transport.get("/v3/refund/domestic/refunds/" + refundNo);
            String status = text(response, "status");
            String normalizedStatus = SUCCESS.equals(status) ? "REFUND_SUCCESS" : status;
            String amount = amountTotal(response.path("amount"), "refund");
            return RefundQueryResult.queried(normalizedStatus, amount, text(response, "refund_id"));
        } catch (ChannelApiException ex) {
            return RefundQueryResult.failure(ex.getMessage());
        }
    }

    @Override
    public ChannelNotification parseNotification(PaymentNotification notification) {
        V3NotificationVerifier.VerifiedNotification verified = V3NotificationVerifier.verifyAndDecrypt(
                notification, "Wechatpay", platformPublicKey, platformSerial(config), apiV3Key);
        JsonNode data = verified.getData();
        String eventType = verified.getEventType();
        if (eventType != null && eventType.contains("REFUND")) {
            return ChannelNotification.refund(text(data, "out_trade_no"), text(data, "out_refund_no"),
                    text(data, "appid"), text(data, "mchid"), text(data, "transaction_id"),
                    text(data, "refund_id"), text(data, "refund_status"),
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

    private static String platformSerial(Wechat config) {
        return PaymentKeys.isNotBlank(config.getPublicKeyId())
                ? config.getPublicKeyId() : config.getPlatformSerialNo();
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
            throw new ChannelHttpException("微信金额字段不是整数分", null);
        }
        return PaymentAmounts.fromFen(amount.get(field).asLong());
    }

    private boolean isDefiniteRefundRejection(JsonNode response) {
        return isDefiniteRefundRejection(text(response, "code"));
    }

    private boolean isDefiniteRefundRejection(String code) {
        return "PARAM_ERROR".equals(code) || "INVALID_REQUEST".equals(code)
                || "ORDER_NOT_EXIST".equals(code) || "REFUND_NOT_EXIST".equals(code);
    }

    private String validClientIp(String ip) {
        if (!PaymentKeys.isNotBlank(ip)) {
            return "127.0.0.1";
        }
        int percent = ip.indexOf('%');
        return percent >= 0 ? ip.substring(0, percent) : ip;
    }

    private String appendQueryParameter(String url, String name, String value) {
        try {
            String encoded = java.net.URLEncoder.encode(value, "UTF-8");
            return url + (url.contains("?") ? "&" : "?") + name + "=" + encoded;
        } catch (Exception ex) {
            throw new IllegalArgumentException("回跳地址编码失败", ex);
        }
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
