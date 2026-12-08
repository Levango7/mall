package com.example.ecommerce.entity;

import java.io.Serializable;
import java.math.BigDecimal;
import java.util.Date;

/** 优惠券模板（活动定义） */
public class CouponTemplate implements Serializable {
    private Long id;
    private String name;
    private Integer couponType; // 1 满减券, 2 折扣券
    private BigDecimal thresholdAmount;
    private BigDecimal discountAmount;
    private BigDecimal discountRate;
    private BigDecimal maxDiscountAmount;
    private Integer scopeType; // 1 全场, 2 指定商品, 3 指定类目
    private Integer totalQuantity;
    private Integer issuedQuantity;
    private Integer usedQuantity;
    private Integer perUserLimit;
    private Date receiveStartTime;
    private Date receiveEndTime;
    private Integer validityType; // 1 固定有效期, 2 领取后 N 天有效
    private Date validStartTime;
    private Date validEndTime;
    private Integer validDays;
    private Integer status; // 0 草稿/未开始, 1 发放中, 2 已结束/停用
    private String description;
    private Date createTime;
    private Date updateTime;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    public Integer getCouponType() { return couponType; }
    public void setCouponType(Integer couponType) { this.couponType = couponType; }
    public BigDecimal getThresholdAmount() { return thresholdAmount; }
    public void setThresholdAmount(BigDecimal thresholdAmount) { this.thresholdAmount = thresholdAmount; }
    public BigDecimal getDiscountAmount() { return discountAmount; }
    public void setDiscountAmount(BigDecimal discountAmount) { this.discountAmount = discountAmount; }
    public BigDecimal getDiscountRate() { return discountRate; }
    public void setDiscountRate(BigDecimal discountRate) { this.discountRate = discountRate; }
    public BigDecimal getMaxDiscountAmount() { return maxDiscountAmount; }
    public void setMaxDiscountAmount(BigDecimal maxDiscountAmount) { this.maxDiscountAmount = maxDiscountAmount; }
    public Integer getScopeType() { return scopeType; }
    public void setScopeType(Integer scopeType) { this.scopeType = scopeType; }
    public Integer getTotalQuantity() { return totalQuantity; }
    public void setTotalQuantity(Integer totalQuantity) { this.totalQuantity = totalQuantity; }
    public Integer getIssuedQuantity() { return issuedQuantity; }
    public void setIssuedQuantity(Integer issuedQuantity) { this.issuedQuantity = issuedQuantity; }
    public Integer getUsedQuantity() { return usedQuantity; }
    public void setUsedQuantity(Integer usedQuantity) { this.usedQuantity = usedQuantity; }
    public Integer getPerUserLimit() { return perUserLimit; }
    public void setPerUserLimit(Integer perUserLimit) { this.perUserLimit = perUserLimit; }
    public Date getReceiveStartTime() { return receiveStartTime; }
    public void setReceiveStartTime(Date receiveStartTime) { this.receiveStartTime = receiveStartTime; }
    public Date getReceiveEndTime() { return receiveEndTime; }
    public void setReceiveEndTime(Date receiveEndTime) { this.receiveEndTime = receiveEndTime; }
    public Integer getValidityType() { return validityType; }
    public void setValidityType(Integer validityType) { this.validityType = validityType; }
    public Date getValidStartTime() { return validStartTime; }
    public void setValidStartTime(Date validStartTime) { this.validStartTime = validStartTime; }
    public Date getValidEndTime() { return validEndTime; }
    public void setValidEndTime(Date validEndTime) { this.validEndTime = validEndTime; }
    public Integer getValidDays() { return validDays; }
    public void setValidDays(Integer validDays) { this.validDays = validDays; }
    public Integer getStatus() { return status; }
    public void setStatus(Integer status) { this.status = status; }
    public String getDescription() { return description; }
    public void setDescription(String description) { this.description = description; }
    public Date getCreateTime() { return createTime; }
    public void setCreateTime(Date createTime) { this.createTime = createTime; }
    public Date getUpdateTime() { return updateTime; }
    public void setUpdateTime(Date updateTime) { this.updateTime = updateTime; }
}
