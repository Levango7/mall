package com.example.ecommerce.dto;

import com.example.ecommerce.entity.OrderItem;

import java.math.BigDecimal;

public class OrderItemView {
    private Long id;
    private Long orderId;
    private Long productId;
    private String productName;
    private Long skuId;
    private String skuCode;
    private String skuName;
    private String skuSpec;
    private String skuImage;
    private BigDecimal price;
    private Integer quantity;
    private BigDecimal subtotal;
    private BigDecimal discountAmount;
    private BigDecimal netAmount;
    private Integer refundedQuantity;
    private BigDecimal refundedAmount;
    private Integer refundableQuantity;
    private BigDecimal refundableAmount;
    /** 当前在途售后占用数量；不等于已成功退款数量 */
    private Integer inflightQuantity;
    /** 当前买家是否已对该明细提交评价 */
    private Boolean reviewed;
    private Long reviewId;

    public static OrderItemView from(OrderItem item) {
        OrderItemView view = new OrderItemView();
        view.id = item.getId();
        view.orderId = item.getOrderId();
        view.productId = item.getProductId();
        view.productName = item.getProductName();
        view.skuId = item.getSkuId();
        view.skuCode = item.getSkuCode();
        view.skuName = item.getSkuName();
        view.skuSpec = item.getSkuSpec();
        view.skuImage = item.getSkuImage();
        view.price = item.getPrice();
        view.quantity = item.getQuantity();
        view.subtotal = item.getPrice().multiply(BigDecimal.valueOf(item.getQuantity()));
        view.discountAmount = item.getDiscountAmount() == null ? BigDecimal.ZERO : item.getDiscountAmount();
        view.netAmount = view.subtotal.subtract(view.discountAmount).max(BigDecimal.ZERO);
        view.refundedQuantity = item.getRefundedQuantity() == null ? 0 : item.getRefundedQuantity();
        view.refundedAmount = item.getRefundedAmount() == null ? BigDecimal.ZERO : item.getRefundedAmount();
        view.refundableQuantity = Math.max(item.getQuantity() - view.refundedQuantity, 0);
        view.refundableAmount = view.netAmount.subtract(view.refundedAmount).max(BigDecimal.ZERO);
        view.inflightQuantity = 0;
        view.reviewed = false;
        view.reviewId = null;
        return view;
    }

    public Long getId() { return id; }
    public Long getOrderId() { return orderId; }
    public Long getProductId() { return productId; }
    public String getProductName() { return productName; }
    public Long getSkuId() { return skuId; }
    public String getSkuCode() { return skuCode; }
    public String getSkuName() { return skuName; }
    public String getSkuSpec() { return skuSpec; }
    public String getSkuImage() { return skuImage; }
    public BigDecimal getPrice() { return price; }
    public Integer getQuantity() { return quantity; }
    public BigDecimal getSubtotal() { return subtotal; }
    public BigDecimal getDiscountAmount() { return discountAmount; }
    public BigDecimal getNetAmount() { return netAmount; }
    public Integer getRefundedQuantity() { return refundedQuantity; }
    public BigDecimal getRefundedAmount() { return refundedAmount; }
    public Integer getRefundableQuantity() { return refundableQuantity; }
    public BigDecimal getRefundableAmount() { return refundableAmount; }
    public Integer getInflightQuantity() { return inflightQuantity; }
    public void setInflightQuantity(Integer inflightQuantity) {
        this.inflightQuantity = inflightQuantity == null ? 0 : inflightQuantity;
    }
    public void setRefundableQuantity(Integer refundableQuantity) {
        this.refundableQuantity = refundableQuantity;
    }
    public void setRefundableAmount(BigDecimal refundableAmount) {
        this.refundableAmount = refundableAmount;
    }
    public Boolean getReviewed() { return reviewed; }
    public void setReviewed(Boolean reviewed) { this.reviewed = reviewed; }
    public Long getReviewId() { return reviewId; }
    public void setReviewId(Long reviewId) { this.reviewId = reviewId; }
}
