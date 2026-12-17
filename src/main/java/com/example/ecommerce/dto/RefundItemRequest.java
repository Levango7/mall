package com.example.ecommerce.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

/** 售后申请中的单个订单明细及数量 */
public class RefundItemRequest {
    @NotNull(message = "订单明细 ID 不能为空")
    private Long orderItemId;

    @NotNull(message = "退款数量不能为空")
    @Min(value = 1, message = "退款数量必须大于 0")
    private Integer quantity;

    public Long getOrderItemId() { return orderItemId; }
    public void setOrderItemId(Long orderItemId) { this.orderItemId = orderItemId; }
    public Integer getQuantity() { return quantity; }
    public void setQuantity(Integer quantity) { this.quantity = quantity; }
}
