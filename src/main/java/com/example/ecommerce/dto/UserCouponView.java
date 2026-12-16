package com.example.ecommerce.dto;

import java.math.BigDecimal;
import java.util.Date;
import java.util.List;

/** 我的优惠券列表项 */
public class UserCouponView {
    private Long userCouponId;
    private String couponNo;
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
    private Integer status;
    private Date receiveTime;
    private Date validStartTime;
    private Date validEndTime;
    private Long orderId;
    private BigDecimal usedDiscountAmount;

    public Long getUserCouponId() { return userCouponId; }
    public void setUserCouponId(Long userCouponId) { this.userCouponId = userCouponId; }
    public String getCouponNo() { return couponNo; }
    public void setCouponNo(String couponNo) { this.couponNo = couponNo; }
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
    public Integer getStatus() { return status; }
    public void setStatus(Integer status) { this.status = status; }
    public Date getReceiveTime() { return receiveTime; }
    public void setReceiveTime(Date receiveTime) { this.receiveTime = receiveTime; }
    public Date getValidStartTime() { return validStartTime; }
    public void setValidStartTime(Date validStartTime) { this.validStartTime = validStartTime; }
    public Date getValidEndTime() { return validEndTime; }
    public void setValidEndTime(Date validEndTime) { this.validEndTime = validEndTime; }
    public Long getOrderId() { return orderId; }
    public void setOrderId(Long orderId) { this.orderId = orderId; }
    public BigDecimal getUsedDiscountAmount() { return usedDiscountAmount; }
    public void setUsedDiscountAmount(BigDecimal usedDiscountAmount) { this.usedDiscountAmount = usedDiscountAmount; }
}
