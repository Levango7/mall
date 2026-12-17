package com.example.ecommerce.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public class AfterSaleTicketRequest {
    @NotNull(message = "订单明细不能为空")
    private Long orderItemId;

    @NotNull(message = "售后类型不能为空")
    private Integer type;

    @NotNull(message = "申请数量不能为空")
    @Min(value = 1, message = "申请数量必须大于 0")
    private Integer quantity;

    @NotBlank(message = "请填写问题描述")
    @Size(max = 200, message = "问题描述不能超过 200 个字符")
    private String reason;

    public Long getOrderItemId() {
        return orderItemId;
    }

    public void setOrderItemId(Long orderItemId) {
        this.orderItemId = orderItemId;
    }

    public Integer getType() {
        return type;
    }

    public void setType(Integer type) {
        this.type = type;
    }

    public Integer getQuantity() {
        return quantity;
    }

    public void setQuantity(Integer quantity) {
        this.quantity = quantity;
    }

    public String getReason() {
        return reason;
    }

    public void setReason(String reason) {
        this.reason = reason;
    }
}
