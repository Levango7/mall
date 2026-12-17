package com.example.ecommerce.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.List;

public class CreateOrderRequest {
    @NotEmpty(message = "请选择要结算的购物车项")
    @Size(max = 100, message = "单次结算不能超过 100 项")
    private List<@NotNull(message = "购物车项 ID 不能为空") Long> cartIds;

    @NotBlank(message = "收件人不能为空")
    @Size(max = 50, message = "收件人不能超过 50 个字符")
    private String recipientName;

    @NotBlank(message = "联系电话不能为空")
    @Pattern(regexp = "^[0-9+\\- ]{6,20}$", message = "联系电话格式不正确")
    private String recipientPhone;

    @NotBlank(message = "收货地址不能为空")
    @Size(max = 200, message = "收货地址不能超过 200 个字符")
    private String recipientAddress;

    @NotBlank(message = "幂等键不能为空")
    @Size(min = 16, max = 64, message = "幂等键长度应为 16-64 个字符")
    private String idempotencyKey;

    /** 可选：使用的用户优惠券 ID */
    private Long userCouponId;

    public List<Long> getCartIds() { return cartIds; }
    public void setCartIds(List<Long> cartIds) { this.cartIds = cartIds; }
    public String getRecipientName() { return recipientName; }
    public void setRecipientName(String recipientName) { this.recipientName = recipientName; }
    public String getRecipientPhone() { return recipientPhone; }
    public void setRecipientPhone(String recipientPhone) { this.recipientPhone = recipientPhone; }
    public String getRecipientAddress() { return recipientAddress; }
    public void setRecipientAddress(String recipientAddress) { this.recipientAddress = recipientAddress; }
    public String getIdempotencyKey() { return idempotencyKey; }
    public void setIdempotencyKey(String idempotencyKey) { this.idempotencyKey = idempotencyKey; }
    public Long getUserCouponId() { return userCouponId; }
    public void setUserCouponId(Long userCouponId) { this.userCouponId = userCouponId; }
}
