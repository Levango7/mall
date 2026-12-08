package com.example.ecommerce.dto;

import com.example.ecommerce.entity.RefundItem;

import java.math.BigDecimal;

public class RefundItemView {
    private Long orderItemId;
    private Integer quantity;
    private BigDecimal grossAmount;
    private BigDecimal discountAmount;
    private BigDecimal refundAmount;

    public static RefundItemView from(RefundItem item) {
        RefundItemView view = new RefundItemView();
        view.orderItemId = item.getOrderItemId();
        view.quantity = item.getQuantity();
        view.grossAmount = item.getGrossAmount();
        view.discountAmount = item.getDiscountAmount();
        view.refundAmount = item.getRefundAmount();
        return view;
    }

    public Long getOrderItemId() { return orderItemId; }
    public Integer getQuantity() { return quantity; }
    public BigDecimal getGrossAmount() { return grossAmount; }
    public BigDecimal getDiscountAmount() { return discountAmount; }
    public BigDecimal getRefundAmount() { return refundAmount; }
}
