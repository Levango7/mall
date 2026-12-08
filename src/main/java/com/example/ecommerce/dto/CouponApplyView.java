package com.example.ecommerce.dto;

import java.math.BigDecimal;
import java.util.HashSet;
import java.util.Set;

/** 下单时优惠券校验/锁定结果 */
public class CouponApplyView {
    private Long userCouponId;
    private String couponNo;
    private BigDecimal discountAmount;
    /** 本单实际参与优惠计算的商品 ID，用于订单明细分摊 */
    private Set<Long> applicableProductIds = new HashSet<>();

    public Long getUserCouponId() { return userCouponId; }
    public void setUserCouponId(Long userCouponId) { this.userCouponId = userCouponId; }
    public String getCouponNo() { return couponNo; }
    public void setCouponNo(String couponNo) { this.couponNo = couponNo; }
    public BigDecimal getDiscountAmount() { return discountAmount; }
    public void setDiscountAmount(BigDecimal discountAmount) { this.discountAmount = discountAmount; }
    public Set<Long> getApplicableProductIds() { return applicableProductIds; }
    public void setApplicableProductIds(Set<Long> applicableProductIds) {
        this.applicableProductIds = applicableProductIds == null ? new HashSet<>() : applicableProductIds;
    }
}
