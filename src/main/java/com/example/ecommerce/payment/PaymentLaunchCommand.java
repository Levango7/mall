package com.example.ecommerce.payment;

import java.math.BigDecimal;

public class PaymentLaunchCommand {
    private final Long orderId;
    private final String orderNo;
    private final String paymentNo;
    private final BigDecimal amount;
    private final String subject;
    private final String notifyUrl;
    private final String returnUrl;
    private final String contextPath;
    private final int timeoutMinutes;
    private final String csrfToken;
    private final String clientIp;
    private final String h5AppName;
    private final String h5AppUrl;
    private final java.util.Date expireTime;

    public PaymentLaunchCommand(Long orderId, String orderNo, String paymentNo, BigDecimal amount,
                                String subject, String notifyUrl, String returnUrl,
                                String contextPath, int timeoutMinutes) {
        this(orderId, orderNo, paymentNo, amount, subject, notifyUrl, returnUrl,
                contextPath, timeoutMinutes, null, null, null, null, null);
    }

    public PaymentLaunchCommand(Long orderId, String orderNo, String paymentNo, BigDecimal amount,
                                String subject, String notifyUrl, String returnUrl,
                                String contextPath, int timeoutMinutes, String csrfToken) {
        this(orderId, orderNo, paymentNo, amount, subject, notifyUrl, returnUrl,
                contextPath, timeoutMinutes, csrfToken, null, null, null, null);
    }

    public PaymentLaunchCommand(Long orderId, String orderNo, String paymentNo, BigDecimal amount,
                                String subject, String notifyUrl, String returnUrl,
                                String contextPath, int timeoutMinutes, String csrfToken,
                                String clientIp, String h5AppName, String h5AppUrl) {
        this(orderId, orderNo, paymentNo, amount, subject, notifyUrl, returnUrl, contextPath,
                timeoutMinutes, csrfToken, clientIp, h5AppName, h5AppUrl, null);
    }

    public PaymentLaunchCommand(Long orderId, String orderNo, String paymentNo, BigDecimal amount,
                                String subject, String notifyUrl, String returnUrl,
                                String contextPath, int timeoutMinutes, String csrfToken,
                                String clientIp, String h5AppName, String h5AppUrl,
                                java.util.Date expireTime) {
        this.orderId = orderId;
        this.orderNo = orderNo;
        this.paymentNo = paymentNo;
        this.amount = amount;
        this.subject = subject;
        this.notifyUrl = notifyUrl;
        this.returnUrl = returnUrl;
        this.contextPath = contextPath;
        this.timeoutMinutes = timeoutMinutes;
        this.csrfToken = csrfToken;
        this.clientIp = clientIp;
        this.h5AppName = h5AppName;
        this.h5AppUrl = h5AppUrl;
        this.expireTime = expireTime;
    }

    public Long getOrderId() { return orderId; }
    public String getOrderNo() { return orderNo; }
    public String getPaymentNo() { return paymentNo; }
    public BigDecimal getAmount() { return amount; }
    public String getSubject() { return subject; }
    public String getNotifyUrl() { return notifyUrl; }
    public String getReturnUrl() { return returnUrl; }
    public String getContextPath() { return contextPath; }
    public int getTimeoutMinutes() { return timeoutMinutes; }
    public String getCsrfToken() { return csrfToken; }
    public String getClientIp() { return clientIp; }
    public String getH5AppName() { return h5AppName; }
    public String getH5AppUrl() { return h5AppUrl; }
    public java.util.Date getExpireTime() { return expireTime; }
}
