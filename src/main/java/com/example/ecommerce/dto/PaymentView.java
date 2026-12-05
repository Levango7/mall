package com.example.ecommerce.dto;

import com.example.ecommerce.entity.Order;
import com.example.ecommerce.entity.Payment;

import java.math.BigDecimal;
import java.util.Date;

public class PaymentView {
    private String paymentNo;
    private Long orderId;
    private String orderNo;
    private BigDecimal amount;
    private Integer status;
    private String statusText;
    private String provider;
    private String channelTradeNo;
    private Date paidTime;
    private Date expireTime;
    private Date createTime;
    private String payUrl;

    public static PaymentView from(Payment payment, Order order, String payUrl) {
        PaymentView view = new PaymentView();
        view.paymentNo = payment.getPaymentNo();
        view.orderId = payment.getOrderId();
        view.orderNo = order == null ? null : order.getOrderNo();
        view.amount = payment.getAmount();
        view.status = payment.getStatus();
        view.statusText = PaymentStatus.textOf(payment.getStatus());
        view.provider = payment.getProvider();
        view.channelTradeNo = payment.getChannelTradeNo();
        view.paidTime = payment.getPaidTime();
        view.expireTime = payment.getExpireTime();
        view.createTime = payment.getCreateTime();
        view.payUrl = payUrl;
        return view;
    }

    public String getPaymentNo() { return paymentNo; }
    public Long getOrderId() { return orderId; }
    public String getOrderNo() { return orderNo; }
    public BigDecimal getAmount() { return amount; }
    public Integer getStatus() { return status; }
    public String getStatusText() { return statusText; }
    public String getProvider() { return provider; }
    public String getChannelTradeNo() { return channelTradeNo; }
    public Date getPaidTime() { return paidTime; }
    public Date getExpireTime() { return expireTime; }
    public Date getCreateTime() { return createTime; }
    public String getPayUrl() { return payUrl; }
}
