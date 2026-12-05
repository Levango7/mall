package com.example.ecommerce.dto;

public class OrderCreateView {
    private Long orderId;
    private String orderNo;

    public OrderCreateView(Long orderId, String orderNo) {
        this.orderId = orderId;
        this.orderNo = orderNo;
    }

    public Long getOrderId() { return orderId; }
    public String getOrderNo() { return orderNo; }
}
