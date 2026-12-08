package com.example.ecommerce.dto;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

/** 明细退款试算结果，不创建退款单、不占用数量 */
public class RefundQuoteView {
    private Long orderId;
    private Integer refundType;
    private BigDecimal totalAmount = BigDecimal.ZERO;
    private List<Item> items = new ArrayList<>();

    public Long getOrderId() { return orderId; }
    public void setOrderId(Long orderId) { this.orderId = orderId; }
    public Integer getRefundType() { return refundType; }
    public void setRefundType(Integer refundType) { this.refundType = refundType; }
    public BigDecimal getTotalAmount() { return totalAmount; }
    public void setTotalAmount(BigDecimal totalAmount) { this.totalAmount = totalAmount; }
    public List<Item> getItems() { return items; }
    public void setItems(List<Item> items) { this.items = items; }

    public static class Item {
        private Long orderItemId;
        private String productName;
        private String skuSpec;
        private Integer quantity;
        private Integer refundableQuantity;
        private BigDecimal grossAmount;
        private BigDecimal discountAmount;
        private BigDecimal refundAmount;

        public Long getOrderItemId() { return orderItemId; }
        public void setOrderItemId(Long orderItemId) { this.orderItemId = orderItemId; }
        public String getProductName() { return productName; }
        public void setProductName(String productName) { this.productName = productName; }
        public String getSkuSpec() { return skuSpec; }
        public void setSkuSpec(String skuSpec) { this.skuSpec = skuSpec; }
        public Integer getQuantity() { return quantity; }
        public void setQuantity(Integer quantity) { this.quantity = quantity; }
        public Integer getRefundableQuantity() { return refundableQuantity; }
        public void setRefundableQuantity(Integer refundableQuantity) { this.refundableQuantity = refundableQuantity; }
        public BigDecimal getGrossAmount() { return grossAmount; }
        public void setGrossAmount(BigDecimal grossAmount) { this.grossAmount = grossAmount; }
        public BigDecimal getDiscountAmount() { return discountAmount; }
        public void setDiscountAmount(BigDecimal discountAmount) { this.discountAmount = discountAmount; }
        public BigDecimal getRefundAmount() { return refundAmount; }
        public void setRefundAmount(BigDecimal refundAmount) { this.refundAmount = refundAmount; }
    }
}
