package com.example.ecommerce.dto;

import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;

/** 优惠券试算请求 */
public class CouponTrialRequest {
    @NotEmpty(message = "请选择要结算的购物车项")
    @Size(max = 100, message = "单次结算不能超过 100 项")
    private List<@NotNull(message = "购物车项 ID 不能为空") Long> cartIds;

    /** 指定使用的用户券 ID；为空时返回最优券 */
    private Long userCouponId;

    public List<Long> getCartIds() { return cartIds; }
    public void setCartIds(List<Long> cartIds) { this.cartIds = cartIds; }
    public Long getUserCouponId() { return userCouponId; }
    public void setUserCouponId(Long userCouponId) { this.userCouponId = userCouponId; }
}
