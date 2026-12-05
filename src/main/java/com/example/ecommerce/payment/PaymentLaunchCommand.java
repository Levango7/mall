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

    public PaymentLaunchCommand(Long orderId, String orderNo, String paymentNo, BigDecimal amount,
                                String subject, String notifyUrl, String returnUrl,
                                String contextPath, int timeoutMinutes) {
        this(orderId, orderNo, paymentNo, amount, subject, notifyUrl, returnUrl,
                contextPath, timeoutMinutes, null);
    }

    public PaymentLaunchCommand(Long orderId, String orderNo, String paymentNo, BigDecimal amount,
                                String subject, String notifyUrl, String returnUrl,
                                String contextPath, int timeoutMinutes, String csrfToken) {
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
}
