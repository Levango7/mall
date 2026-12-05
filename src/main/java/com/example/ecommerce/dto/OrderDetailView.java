package com.example.ecommerce.dto;

import com.example.ecommerce.entity.Order;

import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.stream.Collectors;

public class OrderDetailView {
    private Long id;
    private String orderNo;
    private Long userId;
    private java.math.BigDecimal totalAmount;
    private String recipientName;
    private String recipientPhone;
    private String recipientAddress;
    private Integer status;
    private String statusText;
    private Date createTime;
    private Date updateTime;
    private List<OrderItemView> items;

    public static OrderDetailView from(Order order, List<com.example.ecommerce.entity.OrderItem> items) {
        OrderDetailView view = new OrderDetailView();
        view.id = order.getId();
        view.orderNo = order.getOrderNo();
        view.userId = order.getUserId();
        view.totalAmount = order.getTotalAmount();
        view.recipientName = order.getRecipientName();
        view.recipientPhone = order.getRecipientPhone();
        view.recipientAddress = order.getRecipientAddress();
        view.status = order.getStatus();
        view.statusText = OrderStatus.textOf(order.getStatus());
        view.createTime = order.getCreateTime();
        view.updateTime = order.getUpdateTime();
        view.items = items == null ? Collections.emptyList()
                : items.stream().map(OrderItemView::from).collect(Collectors.toList());
        return view;
    }

    public Long getId() { return id; }
    public String getOrderNo() { return orderNo; }
    public Long getUserId() { return userId; }
    public java.math.BigDecimal getTotalAmount() { return totalAmount; }
    public String getRecipientName() { return recipientName; }
    public String getRecipientPhone() { return recipientPhone; }
    public String getRecipientAddress() { return recipientAddress; }
    public Integer getStatus() { return status; }
    public String getStatusText() { return statusText; }
    public Date getCreateTime() { return createTime; }
    public Date getUpdateTime() { return updateTime; }
    public List<OrderItemView> getItems() { return items; }
}
