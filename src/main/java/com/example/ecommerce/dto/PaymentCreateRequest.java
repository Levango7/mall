package com.example.ecommerce.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public class PaymentCreateRequest {
    @NotNull(message = "订单 ID 不能为空")
    private Long orderId;

    @NotBlank(message = "幂等键不能为空")
    @Size(min = 16, max = 64, message = "幂等键长度应为 16-64 个字符")
    private String idempotencyKey;

    /** 可选支付渠道：ALIPAY / WECHAT / DOUYIN / MOCK；不传使用默认渠道。 */
    @Size(max = 20, message = "支付渠道长度不能超过 20 个字符")
    private String provider;

    public Long getOrderId() { return orderId; }
    public void setOrderId(Long orderId) { this.orderId = orderId; }
    public String getIdempotencyKey() { return idempotencyKey; }
    public void setIdempotencyKey(String idempotencyKey) { this.idempotencyKey = idempotencyKey; }
    public String getProvider() { return provider; }
    public void setProvider(String provider) { this.provider = provider; }
}
