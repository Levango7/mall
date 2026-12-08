package com.example.ecommerce.dto;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

/** 优惠券试算结果：金额与可用券选项 */
public class CouponTrialView {
    private BigDecimal goodsAmount;
    private BigDecimal discountAmount;
    private BigDecimal payableAmount;
    /** 当前购物车优惠力度最大的可用券；没有可用券时为 null */
    private Long bestCouponId;
    /** 实际选中的券：请求指定优先，否则等于 bestCouponId */
    private Long selectedCouponId;
    private List<CouponOptionView> coupons = new ArrayList<>();

    public BigDecimal getGoodsAmount() { return goodsAmount; }
    public void setGoodsAmount(BigDecimal goodsAmount) { this.goodsAmount = goodsAmount; }
    public BigDecimal getDiscountAmount() { return discountAmount; }
    public void setDiscountAmount(BigDecimal discountAmount) { this.discountAmount = discountAmount; }
    public BigDecimal getPayableAmount() { return payableAmount; }
    public void setPayableAmount(BigDecimal payableAmount) { this.payableAmount = payableAmount; }
    public Long getBestCouponId() { return bestCouponId; }
    public void setBestCouponId(Long bestCouponId) { this.bestCouponId = bestCouponId; }
    public Long getSelectedCouponId() { return selectedCouponId; }
    public void setSelectedCouponId(Long selectedCouponId) { this.selectedCouponId = selectedCouponId; }
    public List<CouponOptionView> getCoupons() { return coupons; }
    public void setCoupons(List<CouponOptionView> coupons) { this.coupons = coupons; }
}
