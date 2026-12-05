package com.example.ecommerce.payment;

import com.alipay.api.AlipayApiException;
import com.alipay.api.AlipayClient;
import com.alipay.api.internal.util.AlipaySignature;
import com.alipay.api.request.AlipayTradePagePayRequest;
import com.alipay.api.request.AlipayTradeQueryRequest;
import com.alipay.api.request.AlipayTradeRefundRequest;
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
            if (response == null || !response.isSuccess()) {
                String reason = response == null ? "渠道未返回退款结果"
                        : (response.getSubMsg() == null ? response.getMsg() : response.getSubMsg());
                return RefundResult.failure(reason);
            }
            return RefundResult.success(response.getTradeNo());
        } catch (AlipayApiException ex) {
            throw new IllegalStateException("支付宝退款失败", ex);
        }
    }

    @Override
    public boolean verifySignature(Map<String, String> params) {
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

    private String escapeJson(String value) {
        if (value == null) {
            return "";
        }
        return value.replace("\\", "\\\\").replace("\"", "\\\"");
    }
}
