package com.example.ecommerce.dto;

import javax.validation.constraints.NotBlank;
import javax.validation.constraints.NotNull;
import javax.validation.constraints.Size;

public class PaymentCreateRequest {
    @NotNull(message = "订单 ID 不能为空")
    private Long orderId;

    @NotBlank(message = "幂等键不能为空")
    @Size(min = 16, max = 64, message = "幂等键长度应为 16-64 个字符")
    private String idempotencyKey;

    public Long getOrderId() { return orderId; }
    public void setOrderId(Long orderId) { this.orderId = orderId; }
    public String getIdempotencyKey() { return idempotencyKey; }
    public void setIdempotencyKey(String idempotencyKey) { this.idempotencyKey = idempotencyKey; }
}
