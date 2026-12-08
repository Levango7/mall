package com.example.ecommerce.dto;

import java.util.Date;

public class OrderCreateView {
    private Long orderId;
    private String orderNo;
    private Date expireTime;
    private long remainingSeconds;

    public OrderCreateView(Long orderId, String orderNo) {
        this.orderId = orderId;
        this.orderNo = orderNo;
    }

    public Long getOrderId() { return orderId; }
    public String getOrderNo() { return orderNo; }
    public Date getExpireTime() { return expireTime; }
    public void setExpireTime(Date expireTime) { this.expireTime = expireTime; }
    public long getRemainingSeconds() { return remainingSeconds; }
    public void setRemainingSeconds(long remainingSeconds) { this.remainingSeconds = remainingSeconds; }
}
