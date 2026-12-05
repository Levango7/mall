package com.example.ecommerce.dto;

import javax.validation.constraints.NotNull;
import javax.validation.constraints.Size;

public class RefundApplyRequest {
    @NotNull(message = "订单 ID 不能为空")
    private Long orderId;

    @Size(max = 200, message = "退款原因不能超过 200 字")
    private String reason;

    public Long getOrderId() { return orderId; }
    public void setOrderId(Long orderId) { this.orderId = orderId; }

    public String getReason() { return reason; }
    public void setReason(String reason) { this.reason = reason; }
}
