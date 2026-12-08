package com.example.ecommerce.payment;

/**
 * 本次请求相关的回调地址与上下文路径。配置留空时由控制器按当前请求推导。
 */
public class PaymentUrls {
    private final String notifyUrl;
    private final String returnUrl;
    private final String contextPath;
    private final String baseUrl;
    private final String clientIp;

    public PaymentUrls(String notifyUrl, String returnUrl, String contextPath) {
        this(notifyUrl, returnUrl, contextPath, "", null);
    }

    public PaymentUrls(String notifyUrl, String returnUrl, String contextPath,
                       String baseUrl, String clientIp) {
        this.notifyUrl = notifyUrl;
        this.returnUrl = returnUrl;
        this.contextPath = contextPath == null ? "" : contextPath;
        this.baseUrl = baseUrl == null ? "" : baseUrl;
        this.clientIp = clientIp;
    }

    public String getNotifyUrl() { return notifyUrl; }
    public String getReturnUrl() { return returnUrl; }
    public String getContextPath() { return contextPath; }
    public String getBaseUrl() { return baseUrl; }
    public String getClientIp() { return clientIp; }

    public String cashierUrl(String paymentNo) {
        return contextPath + "/api/payment/cashier/" + paymentNo;
    }

    public String paymentPageUrl(String paymentNo) {
        return contextPath + "/payment.html?paymentNo=" + paymentNo;
    }

    public String channelReturnUrl(String provider, String paymentNo) {
        String base = PaymentKeys.isNotBlank(returnUrl) ? returnUrl : baseUrl + "/api/payment/return";
        if (PaymentGatewayRegistry.normalize(provider).equals("ALIPAY")) {
            return base;
        }
        // 新渠道回跳只带本地支付单号，最终入账仍以通知/查单为准。
        String separator = base.contains("?") ? "&" : "?";
        return base + separator + "paymentNo=" + paymentNo;
    }
}
