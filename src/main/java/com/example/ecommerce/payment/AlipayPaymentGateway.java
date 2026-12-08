package com.example.ecommerce.payment;

import com.alipay.api.AlipayApiException;
import com.alipay.api.AlipayClient;
import com.alipay.api.internal.util.AlipaySignature;
import com.alipay.api.request.AlipayTradeFastpayRefundQueryRequest;
import com.alipay.api.request.AlipayTradePagePayRequest;
import com.alipay.api.request.AlipayTradeQueryRequest;
import com.alipay.api.request.AlipayTradeRefundRequest;
import com.alipay.api.response.AlipayTradeFastpayRefundQueryResponse;
import com.alipay.api.response.AlipayTradeQueryResponse;
import com.alipay.api.response.AlipayTradeRefundResponse;

import java.math.RoundingMode;
import java.util.HashMap;
import java.util.Map;

/**
 * 支付宝电脑网站支付实现。
 */
public class AlipayPaymentGateway implements PaymentGateway {
    public static final String PROVIDER = "ALIPAY";

    private final AlipayClient client;
    private final String appId;
    private final String publicKey;
    private final String charset;
    private final String signType;

    public AlipayPaymentGateway(AlipayClient client, String appId, String publicKey,
                                String charset, String signType) {
        this.client = client;
        this.appId = appId;
        this.publicKey = publicKey;
        this.charset = charset;
        this.signType = signType;
    }

    @Override
    public String provider() {
        return PROVIDER;
    }

    @Override
    public String appId() {
        return appId;
    }

    @Override
    public PaymentLaunchResult launch(PaymentLaunchCommand command) {
        AlipayTradePagePayRequest request = new AlipayTradePagePayRequest();
        request.setNotifyUrl(command.getNotifyUrl());
        request.setReturnUrl(command.getReturnUrl());
        request.setBizContent("{"
                + "\"out_trade_no\":\"" + escapeJson(command.getPaymentNo()) + "\","
                + "\"total_amount\":\"" + command.getAmount().setScale(2, RoundingMode.HALF_UP).toPlainString() + "\","
                + "\"subject\":\"" + escapeJson(command.getSubject()) + "\","
                + "\"product_code\":\"FAST_INSTANT_TRADE_PAY\","
                + "\"timeout_express\":\"" + command.getTimeoutMinutes() + "m\""
                + "}");
        try {
            String body = client.pageExecute(request).getBody();
            return new PaymentLaunchResult(null, body);
        } catch (AlipayApiException ex) {
            throw new IllegalStateException("支付宝下单失败", ex);
        }
    }

    @Override
    public PaymentQueryResult query(String paymentNo) {
        AlipayTradeQueryRequest request = new AlipayTradeQueryRequest();
        request.setBizContent("{\"out_trade_no\":\"" + escapeJson(paymentNo) + "\"}");
        try {
            AlipayTradeQueryResponse response = client.execute(request);
            if (response == null || !response.isSuccess()) {
                return new PaymentQueryResult(null, null, null);
            }
            return new PaymentQueryResult(response.getTradeNo(), response.getTradeStatus(),
                    response.getTotalAmount());
        } catch (AlipayApiException ex) {
            throw new IllegalStateException("支付宝查单失败", ex);
        }
    }

    @Override
    public RefundResult refund(RefundCommand command) {
        AlipayTradeRefundRequest request = new AlipayTradeRefundRequest();
        request.setBizContent("{"
                + "\"out_trade_no\":\"" + escapeJson(command.getPaymentNo()) + "\","
                + "\"refund_amount\":\"" + command.getAmount().setScale(2, RoundingMode.HALF_UP).toPlainString() + "\","
                + "\"out_request_no\":\"" + escapeJson(command.getRefundNo()) + "\","
                + "\"refund_reason\":\"" + escapeJson(command.getReason()) + "\""
                + "}");
        try {
            AlipayTradeRefundResponse response = client.execute(request);
            if (response == null) {
                return RefundResult.unknown("渠道未返回退款结果");
            }
            if (response.isSuccess() && "Y".equalsIgnoreCase(response.getFundChange())) {
                return RefundResult.success(response.getTradeNo());
            }
            String subCode = response.getSubCode();
            String reason = response.getSubMsg() == null ? response.getMsg() : response.getSubMsg();
            if (response.isSuccess()) {
                // code=10000 但 fund_change != Y：不能据此认定退款成功或失败，必须查单
                return RefundResult.unknown("渠道未确认资金变化: fund_change="
                        + response.getFundChange());
            }
            if (isDefiniteBusinessRejection(subCode)) {
                return RefundResult.failure(reason);
            }
            // 未列入明确业务拒绝的错误码（含 20000/aop.unknow-error、限流、系统错误）
            // 都不能证明渠道未退款，必须保持退款中并通过查单确认。
            return RefundResult.unknown(reason);
        } catch (AlipayApiException ex) {
            throw new IllegalStateException("支付宝退款失败", ex);
        }
    }

    @Override
    public RefundQueryResult queryRefund(String paymentNo, String refundNo) {
        AlipayTradeFastpayRefundQueryRequest request = new AlipayTradeFastpayRefundQueryRequest();
        request.setBizContent("{"
                + "\"out_trade_no\":\"" + escapeJson(paymentNo) + "\","
                + "\"out_request_no\":\"" + escapeJson(refundNo) + "\""
                + "}");
        try {
            AlipayTradeFastpayRefundQueryResponse response = client.execute(request);
            if (response == null || !response.isSuccess()) {
                String reason = response == null ? "渠道未返回退款查询结果"
                        : (response.getSubMsg() == null ? response.getMsg() : response.getSubMsg());
                return RefundQueryResult.failure(reason);
            }
            return RefundQueryResult.queried(response.getRefundStatus(),
                    response.getRefundAmount(), response.getTradeNo());
        } catch (AlipayApiException ex) {
            throw new IllegalStateException("支付宝退款查询失败", ex);
        }
    }

    @Override
    public ChannelNotification parseNotification(PaymentNotification notification) {
        Map<String, String> params = notification.getFormParams();
        if (!verifySignature(params)) {
            throw new NotificationParseException("SIGN_INVALID", "支付宝回调验签失败");
        }
        String tradeStatus = params.get("trade_status");
        return ChannelNotification.payment(params.get("out_trade_no"), params.get("app_id"), null,
                params.get("trade_no"), tradeStatus, params.get("total_amount"), null);
    }

    @Override
    public boolean verifyReturnSignature(Map<String, String> params) {
        return verifySignature(params);
    }

    private boolean verifySignature(Map<String, String> params) {
        if (params == null || params.get("sign") == null) {
            return false;
        }
        try {
            // rsaCheckV1 会原地移除 sign 与 sign_type，必须传副本；
            // 异步通知签名内容不含 sign_type，因此使用 V1 而非 V2。
            return AlipaySignature.rsaCheckV1(new HashMap<>(params), publicKey, charset, signType);
        } catch (AlipayApiException ex) {
            return false;
        }
    }

    private boolean isDefiniteBusinessRejection(String subCode) {
        if (subCode == null) {
            return false;
        }
        // 仅列入可以确定退款未被受理的参数/交易状态类错误；其余错误一律按未知处理。
        return "ACQ.TRADE_NOT_EXIST".equalsIgnoreCase(subCode)
                || "ACQ.TRADE_STATUS_ERROR".equalsIgnoreCase(subCode)
                || "ACQ.REFUND_AMT_NOT_EQUAL_TOTAL".equalsIgnoreCase(subCode)
                || "ACQ.INVALID_PARAMETER".equalsIgnoreCase(subCode)
                || "ACQ.REASON_TOO_LONG".equalsIgnoreCase(subCode);
    }

    private String escapeJson(String value) {
        if (value == null) {
            return "";
        }
        return value.replace("\\", "\\\\").replace("\"", "\\\"");
    }
}
