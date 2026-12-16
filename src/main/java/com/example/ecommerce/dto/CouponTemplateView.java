package com.example.ecommerce.dto;

import com.example.ecommerce.entity.CouponTemplate;

import java.math.BigDecimal;
import java.util.Date;
import java.util.List;

/** 优惠券模板展示：用户领券中心与管理员券管理共用 */
public class CouponTemplateView {
    private Long id;
    private String name;
    private Integer couponType;
    private BigDecimal thresholdAmount;
    private BigDecimal discountAmount;
    private BigDecimal discountRate;
    private BigDecimal maxDiscountAmount;
    private Integer scopeType;
    /** 范围目标名称，如商品名或类目名；全场为空 */
    private List<String> scopeNames;
    /** 已不存在的历史范围目标数量，供管理端提示 */
    private Integer missingScopeCount;
    private Integer totalQuantity;
    private Integer issuedQuantity;
    private Integer usedQuantity;
    private Integer perUserLimit;
    private Date receiveStartTime;
    private Date receiveEndTime;
    private Integer validityType;
    private Date validStartTime;
    private Date validEndTime;
    private Integer validDays;
    private Integer status;
    private String description;
    private Date createTime;
    private Date updateTime;

    /** 当前用户已领取数量，仅领券中心返回 */
    private Integer claimedByUser;
    /** 剩余可领数量 */
    private Integer remainingQuantity;
    /** 当前用户现在是否可以领取 */
    private boolean canClaim;
    /** 不可领取原因；可领取时为空 */
    private String claimBlockedReason;

    public static CouponTemplateView from(CouponTemplate template) {
        CouponTemplateView view = new CouponTemplateView();
        view.id = template.getId();
        view.name = template.getName();
        view.couponType = template.getCouponType();
        view.thresholdAmount = template.getThresholdAmount();
        view.discountAmount = template.getDiscountAmount();
        view.discountRate = template.getDiscountRate();
        view.maxDiscountAmount = template.getMaxDiscountAmount();
        view.scopeType = template.getScopeType();
        view.totalQuantity = template.getTotalQuantity();
        view.issuedQuantity = template.getIssuedQuantity();
        view.usedQuantity = template.getUsedQuantity();
        view.perUserLimit = template.getPerUserLimit();
        view.receiveStartTime = template.getReceiveStartTime();
        view.receiveEndTime = template.getReceiveEndTime();
        view.validityType = template.getValidityType();
        view.validStartTime = template.getValidStartTime();
        view.validEndTime = template.getValidEndTime();
        view.validDays = template.getValidDays();
        view.status = template.getStatus();
        view.description = template.getDescription();
        view.createTime = template.getCreateTime();
        view.updateTime = template.getUpdateTime();
        return view;
    }

    public Long getId() { return id; }
    public String getName() { return name; }
    public Integer getCouponType() { return couponType; }
    public BigDecimal getThresholdAmount() { return thresholdAmount; }
    public BigDecimal getDiscountAmount() { return discountAmount; }
    public BigDecimal getDiscountRate() { return discountRate; }
    public BigDecimal getMaxDiscountAmount() { return maxDiscountAmount; }
    public Integer getScopeType() { return scopeType; }
    public List<String> getScopeNames() { return scopeNames; }
    public void setScopeNames(List<String> scopeNames) { this.scopeNames = scopeNames; }
    public Integer getMissingScopeCount() { return missingScopeCount; }
    public void setMissingScopeCount(Integer missingScopeCount) { this.missingScopeCount = missingScopeCount; }
    public Integer getTotalQuantity() { return totalQuantity; }
    public Integer getIssuedQuantity() { return issuedQuantity; }
    public Integer getUsedQuantity() { return usedQuantity; }
    public Integer getPerUserLimit() { return perUserLimit; }
    public Date getReceiveStartTime() { return receiveStartTime; }
    public Date getReceiveEndTime() { return receiveEndTime; }
    public Integer getValidityType() { return validityType; }
    public Date getValidStartTime() { return validStartTime; }
    public Date getValidEndTime() { return validEndTime; }
    public Integer getValidDays() { return validDays; }
    public Integer getStatus() { return status; }
    public String getDescription() { return description; }
    public Date getCreateTime() { return createTime; }
    public Date getUpdateTime() { return updateTime; }
    public Integer getClaimedByUser() { return claimedByUser; }
    public void setClaimedByUser(Integer claimedByUser) { this.claimedByUser = claimedByUser; }
    public Integer getRemainingQuantity() { return remainingQuantity; }
    public void setRemainingQuantity(Integer remainingQuantity) { this.remainingQuantity = remainingQuantity; }
    public boolean isCanClaim() { return canClaim; }
    public void setCanClaim(boolean canClaim) { this.canClaim = canClaim; }
    public String getClaimBlockedReason() { return claimBlockedReason; }
    public void setClaimBlockedReason(String claimBlockedReason) { this.claimBlockedReason = claimBlockedReason; }
}
