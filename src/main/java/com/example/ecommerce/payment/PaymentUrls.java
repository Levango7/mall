package com.example.ecommerce.payment;

/**
 * 本次请求相关的回调地址与上下文路径。配置留空时由控制器按当前请求推导。
 */
public class PaymentUrls {
    private final String notifyUrl;
    private final String returnUrl;
    private final String contextPath;

    public PaymentUrls(String notifyUrl, String returnUrl, String contextPath) {
        this.notifyUrl = notifyUrl;
        this.returnUrl = returnUrl;
        this.contextPath = contextPath == null ? "" : contextPath;
    }

    public String getNotifyUrl() { return notifyUrl; }
    public String getReturnUrl() { return returnUrl; }
    public String getContextPath() { return contextPath; }

    public String cashierUrl(String paymentNo) {
        return contextPath + "/api/payment/cashier/" + paymentNo;
    }

    public String paymentPageUrl(String paymentNo) {
        return contextPath + "/payment.html?paymentNo=" + paymentNo;
    }
}
