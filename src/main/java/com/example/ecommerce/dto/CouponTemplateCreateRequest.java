package com.example.ecommerce.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.util.Date;
import java.util.List;

/** 管理员创建优惠券模板请求 */
public class CouponTemplateCreateRequest {
    @NotBlank(message = "优惠券名称不能为空")
    @Size(max = 100, message = "优惠券名称不能超过 100 个字符")
    private String name;

    /** 1 满减券，2 折扣券 */
    @NotNull(message = "请选择优惠券类型")
    @Min(value = 1, message = "优惠券类型不合法")
    @Max(value = 2, message = "优惠券类型不合法")
    private Integer couponType;

    @DecimalMin(value = "0.00", message = "使用门槛不能小于 0")
    private BigDecimal thresholdAmount;

    private BigDecimal discountAmount;
    private BigDecimal discountRate;
    private BigDecimal maxDiscountAmount;

    /** 1 全场，2 指定商品，3 指定类目 */
    @NotNull(message = "请选择适用范围")
    @Min(value = 1, message = "适用范围不合法")
    @Max(value = 3, message = "适用范围不合法")
    private Integer scopeType;

    /** scopeType=2/3 时的商品 ID 或类目 ID 集合；全场券忽略该字段 */
    @Size(max = 100, message = "适用范围最多选择 100 个目标")
    private List<Long> targetIds;

    @NotNull(message = "发行总量不能为空")
    @Min(value = 0, message = "发行总量不能小于 0")
    private Integer totalQuantity;

    @NotNull(message = "每人限领数量不能为空")
    @Min(value = 1, message = "每人限领数量至少为 1")
    private Integer perUserLimit;

    @NotNull(message = "领取开始时间不能为空")
    private Date receiveStartTime;

    @NotNull(message = "领取结束时间不能为空")
    private Date receiveEndTime;

    /** 1 固定有效期，2 领取后 N 天有效 */
    @NotNull(message = "请选择有效期类型")
    @Min(value = 1, message = "有效期类型不合法")
    @Max(value = 2, message = "有效期类型不合法")
    private Integer validityType;

    private Date validStartTime;
    private Date validEndTime;
    private Integer validDays;

    @Size(max = 500, message = "优惠券说明不能超过 500 个字符")
    private String description;

    /** 0 草稿，1 发放中，2 停用；默认 0 */
    @Min(value = 0, message = "状态不合法")
    @Max(value = 2, message = "状态不合法")
    private Integer status;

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
    public List<Long> getTargetIds() { return targetIds; }
    public void setTargetIds(List<Long> targetIds) { this.targetIds = targetIds; }
    public Integer getTotalQuantity() { return totalQuantity; }
    public void setTotalQuantity(Integer totalQuantity) { this.totalQuantity = totalQuantity; }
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
    public String getDescription() { return description; }
    public void setDescription(String description) { this.description = description; }
    public Integer getStatus() { return status; }
    public void setStatus(Integer status) { this.status = status; }
}
