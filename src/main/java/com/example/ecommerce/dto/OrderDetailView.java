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
    private java.math.BigDecimal goodsAmount;
    private java.math.BigDecimal discountAmount;
    private Integer refundMode;
    private String couponNo;
    private String recipientName;
    private String recipientPhone;
    private String recipientAddress;
    private Integer status;
    private String statusText;
    private String shippingCompany;
    private String shippingNo;
    private Date shipTime;
    private Date completeTime;
    private Date expireTime;
    private Date refundDeadline;
    private long remainingSeconds;
    private OrderPaymentView payment;
    private Date createTime;
    private Date updateTime;
    private List<OrderItemView> items;

    public static OrderDetailView from(Order order, List<com.example.ecommerce.entity.OrderItem> items) {
        OrderDetailView view = new OrderDetailView();
        view.id = order.getId();
        view.orderNo = order.getOrderNo();
        view.userId = order.getUserId();
        view.totalAmount = order.getTotalAmount();
        view.goodsAmount = order.getGoodsAmount();
        view.discountAmount = order.getDiscountAmount();
        view.refundMode = order.getRefundMode();
        view.couponNo = order.getCouponNo();
        view.recipientName = order.getRecipientName();
        view.recipientPhone = order.getRecipientPhone();
        view.recipientAddress = order.getRecipientAddress();
        view.status = order.getStatus();
        view.statusText = OrderStatus.textOf(order.getStatus());
        view.shippingCompany = order.getShippingCompany();
        view.shippingNo = order.getShippingNo();
        view.shipTime = order.getShipTime();
        view.completeTime = order.getCompleteTime();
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
    public java.math.BigDecimal getGoodsAmount() { return goodsAmount; }
    public java.math.BigDecimal getDiscountAmount() { return discountAmount; }
    public Integer getRefundMode() { return refundMode; }
    public String getCouponNo() { return couponNo; }
    public String getRecipientName() { return recipientName; }
    public String getRecipientPhone() { return recipientPhone; }
    public String getRecipientAddress() { return recipientAddress; }
    public Integer getStatus() { return status; }
    public String getStatusText() { return statusText; }
    public String getShippingCompany() { return shippingCompany; }
    public String getShippingNo() { return shippingNo; }
    public Date getShipTime() { return shipTime; }
    public Date getCompleteTime() { return completeTime; }
    public Date getExpireTime() { return expireTime; }
    public void setExpireTime(Date expireTime) { this.expireTime = expireTime; }
    public Date getRefundDeadline() { return refundDeadline; }
    public void setRefundDeadline(Date refundDeadline) { this.refundDeadline = refundDeadline; }
    public long getRemainingSeconds() { return remainingSeconds; }
    public void setRemainingSeconds(long remainingSeconds) { this.remainingSeconds = remainingSeconds; }
    public OrderPaymentView getPayment() { return payment; }
    public void setPayment(OrderPaymentView payment) { this.payment = payment; }
    public Date getCreateTime() { return createTime; }
    public Date getUpdateTime() { return updateTime; }
    public List<OrderItemView> getItems() { return items; }
}
