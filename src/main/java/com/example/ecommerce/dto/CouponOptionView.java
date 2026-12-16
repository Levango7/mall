package com.example.ecommerce.dto;

import java.math.BigDecimal;
import java.util.Date;
import java.util.List;

/** 试算时单个可用优惠券的计算结果 */
public class CouponOptionView {
    private Long userCouponId;
    private Long templateId;
    private String name;
    private Integer couponType;
    private BigDecimal thresholdAmount;
    private BigDecimal faceAmount;
    private BigDecimal discountRate;
    private BigDecimal maxDiscountAmount;
    private Integer scopeType;
    private List<String> scopeNames;
    private String description;
    private Date validStartTime;
    private Date validEndTime;
    private boolean available;
    private String unavailableReason;
    private BigDecimal calculatedDiscount;

    public Long getUserCouponId() { return userCouponId; }
    public void setUserCouponId(Long userCouponId) { this.userCouponId = userCouponId; }
    public Long getTemplateId() { return templateId; }
    public void setTemplateId(Long templateId) { this.templateId = templateId; }
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    public Integer getCouponType() { return couponType; }
    public void setCouponType(Integer couponType) { this.couponType = couponType; }
    public BigDecimal getThresholdAmount() { return thresholdAmount; }
    public void setThresholdAmount(BigDecimal thresholdAmount) { this.thresholdAmount = thresholdAmount; }
    public BigDecimal getFaceAmount() { return faceAmount; }
    public void setFaceAmount(BigDecimal faceAmount) { this.faceAmount = faceAmount; }
    public BigDecimal getDiscountRate() { return discountRate; }
    public void setDiscountRate(BigDecimal discountRate) { this.discountRate = discountRate; }
    public BigDecimal getMaxDiscountAmount() { return maxDiscountAmount; }
    public void setMaxDiscountAmount(BigDecimal maxDiscountAmount) { this.maxDiscountAmount = maxDiscountAmount; }
    public Integer getScopeType() { return scopeType; }
    public void setScopeType(Integer scopeType) { this.scopeType = scopeType; }
    public List<String> getScopeNames() { return scopeNames; }
    public void setScopeNames(List<String> scopeNames) { this.scopeNames = scopeNames; }
    public String getDescription() { return description; }
    public void setDescription(String description) { this.description = description; }
    public Date getValidStartTime() { return validStartTime; }
    public void setValidStartTime(Date validStartTime) { this.validStartTime = validStartTime; }
    public Date getValidEndTime() { return validEndTime; }
    public void setValidEndTime(Date validEndTime) { this.validEndTime = validEndTime; }
    public boolean isAvailable() { return available; }
    public void setAvailable(boolean available) { this.available = available; }
    public String getUnavailableReason() { return unavailableReason; }
    public void setUnavailableReason(String unavailableReason) { this.unavailableReason = unavailableReason; }
    public BigDecimal getCalculatedDiscount() { return calculatedDiscount; }
    public void setCalculatedDiscount(BigDecimal calculatedDiscount) { this.calculatedDiscount = calculatedDiscount; }
}
