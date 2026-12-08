package com.example.ecommerce.payment;

import com.alipay.api.AlipayApiException;
import com.alipay.api.internal.util.AlipaySignature;

import java.math.RoundingMode;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.util.Base64;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 本地模拟网关：用于未配置支付宝凭证时跑通支付闭环。
 * 密钥对在进程内生成，私钥不对外暴露；回调使用与支付宝相同的签名算法，
 * 由同一个验签实现校验，因此测试覆盖的是真实验签路径。
 */
public class MockPaymentGateway implements PaymentGateway {
    public static final String PROVIDER = "MOCK";
    public static final String APP_ID = "MOCK_APP_ID_20260001";
    public static final String TRADE_SUCCESS = "TRADE_SUCCESS";
    public static final String WAIT_BUYER_PAY = "WAIT_BUYER_PAY";

    private static final String CHARSET = "UTF-8";
    private static final String SIGN_TYPE = "RSA2";

    private final String privateKey;
    private final String publicKey;
    private final Map<String, String> tradeStatus = new ConcurrentHashMap<>();
    private final Map<String, String> tradeNos = new ConcurrentHashMap<>();
    private final Map<String, String> amounts = new ConcurrentHashMap<>();
    private final Map<String, String> refundAmounts = new ConcurrentHashMap<>();

    public MockPaymentGateway() {
        try {
            KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
            generator.initialize(2048);
            KeyPair keyPair = generator.generateKeyPair();
            this.privateKey = Base64.getEncoder().encodeToString(keyPair.getPrivate().getEncoded());
            this.publicKey = Base64.getEncoder().encodeToString(keyPair.getPublic().getEncoded());
        } catch (Exception ex) {
            throw new IllegalStateException("初始化模拟支付网关密钥失败", ex);
        }
    }

    @Override
    public String provider() {
        return PROVIDER;
    }

    @Override
    public String appId() {
        return APP_ID;
    }

    @Override
    public PaymentLaunchResult launch(PaymentLaunchCommand command) {
        String amount = command.getAmount().setScale(2, RoundingMode.HALF_UP).toPlainString();
        String contextPath = command.getContextPath() == null ? "" : command.getContextPath();
        String confirmAction = contextPath + "/api/payment/mock/confirm?paymentNo=" + command.getPaymentNo();
        String orderUrl = contextPath + "/order.html?orderId=" + command.getOrderId();
        String html = "<!DOCTYPE html>\n"
                + "<html lang=\"zh-CN\">\n"
                + "<head>\n"
                + "<meta charset=\"UTF-8\">\n"
                + "<meta name=\"viewport\" content=\"width=device-width, initial-scale=1\">\n"
                + "<title>模拟支付收银台</title>\n"
                + "</head>\n"
                + "<body>\n"
                + "<main>\n"
                + "<h1>模拟支付收银台</h1>\n"
                + "<p>本页面仅用于本地演示，不会产生真实扣款。</p>\n"
                + "<p>支付单号：<span id=\"paymentNo\">" + escapeHtml(command.getPaymentNo()) + "</span></p>\n"
                + "<p>订单号：<span id=\"orderNo\">" + escapeHtml(command.getOrderNo()) + "</span></p>\n"
                + "<p>应付金额：<span id=\"amount\">¥" + escapeHtml(amount) + "</span></p>\n"
                + "<form method=\"post\" action=\"" + escapeHtml(confirmAction) + "\">\n"
                + "<input type=\"hidden\" name=\"_csrf\" value=\""
                + escapeHtml(command.getCsrfToken() == null ? "" : command.getCsrfToken()) + "\">\n"
                + "<button type=\"submit\" id=\"confirmPay\">确认支付</button>\n"
                + "</form>\n"
                + "<p><a href=\"" + escapeHtml(orderUrl) + "\">暂不支付，返回订单</a></p>\n"
                + "</main>\n"
                + "</body>\n"
                + "</html>\n";
        return new PaymentLaunchResult(null, html);
    }

    @Override
    public PaymentQueryResult query(String paymentNo) {
        return new PaymentQueryResult(tradeNos.get(paymentNo),
                tradeStatus.getOrDefault(paymentNo, WAIT_BUYER_PAY),
                amounts.get(paymentNo));
    }

    @Override
    public RefundResult refund(RefundCommand command) {
        // 同一退款单号重复调用保持首次金额并按幂等成功处理；
        // 不同退款单号允许部分退款，累计金额由退款服务在支付单行锁内校验。
        refundAmounts.putIfAbsent(command.getRefundNo(),
                command.getAmount().setScale(2, RoundingMode.HALF_UP).toPlainString());
        return RefundResult.success(tradeNos.get(command.getPaymentNo()));
    }

    @Override
    public RefundQueryResult queryRefund(String paymentNo, String refundNo) {
        String amount = refundAmounts.get(refundNo);
        if (amount == null) {
            return RefundQueryResult.queried(null, null, tradeNos.get(paymentNo));
        }
        return RefundQueryResult.queried("REFUND_SUCCESS", amount, tradeNos.get(paymentNo));
    }

    @Override
    public ChannelNotification parseNotification(PaymentNotification notification) {
        Map<String, String> params = notification.getFormParams();
        if (!verifySignature(params)) {
            throw new NotificationParseException("SIGN_INVALID", "模拟网关回调验签失败");
        }
        return ChannelNotification.payment(params.get("out_trade_no"), params.get("app_id"), null,
                params.get("trade_no"), params.get("trade_status"), params.get("total_amount"), null);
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
            return AlipaySignature.rsaCheckV1(new HashMap<>(params), publicKey, CHARSET, SIGN_TYPE);
        } catch (AlipayApiException ex) {
            return false;
        }
    }

    /** 记录模拟交易状态，供查单兜底使用 */
    public void markPaid(String paymentNo, String tradeNo, String amount) {
        tradeNos.put(paymentNo, tradeNo);
        amounts.put(paymentNo, amount);
        tradeStatus.put(paymentNo, TRADE_SUCCESS);
    }

    /** 构造与支付宝异步通知参数形状一致、且带合法签名的回调参数 */
    public Map<String, String> buildSuccessNotify(String paymentNo, String tradeNo, String amount) {
        Map<String, String> params = new LinkedHashMap<>();
        params.put("app_id", APP_ID);
        params.put("out_trade_no", paymentNo);
        params.put("trade_no", tradeNo);
        params.put("trade_status", TRADE_SUCCESS);
        params.put("total_amount", amount);
        params.put("charset", CHARSET);
        try {
            String content = AlipaySignature.getSignContent(params);
            params.put("sign", AlipaySignature.rsaSign(content, privateKey, CHARSET, SIGN_TYPE));
        } catch (AlipayApiException ex) {
            throw new IllegalStateException("模拟网关签名失败", ex);
        }
        params.put("sign_type", SIGN_TYPE);
        return params;
    }

    private String escapeHtml(String value) {
        if (value == null) {
            return "";
        }
        return value.replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                .replace("\"", "&quot;")
                .replace("'", "&#39;");
    }
}
