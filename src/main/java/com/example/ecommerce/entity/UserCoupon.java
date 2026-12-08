package com.example.ecommerce.entity;

import java.io.Serializable;
import java.math.BigDecimal;
import java.util.Date;

/** 用户领取的优惠券实例 */
public class UserCoupon implements Serializable {
    private Long id;
    private String couponNo;
    private Long templateId;
    private Long userId;
    private Integer status; // 0 未使用, 1 已锁定, 2 已使用, 3 已过期, 4 已作废
    private Date receiveTime;
    private Date validStartTime;
    private Date validEndTime;
    private Long orderId;
    private BigDecimal discountAmount;
    private Date lockTime;
    private Date usedTime;
    private Date createTime;
    private Date updateTime;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public String getCouponNo() { return couponNo; }
    public void setCouponNo(String couponNo) { this.couponNo = couponNo; }
    public Long getTemplateId() { return templateId; }
    public void setTemplateId(Long templateId) { this.templateId = templateId; }
    public Long getUserId() { return userId; }
    public void setUserId(Long userId) { this.userId = userId; }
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
    public BigDecimal getDiscountAmount() { return discountAmount; }
    public void setDiscountAmount(BigDecimal discountAmount) { this.discountAmount = discountAmount; }
    public Date getLockTime() { return lockTime; }
    public void setLockTime(Date lockTime) { this.lockTime = lockTime; }
    public Date getUsedTime() { return usedTime; }
    public void setUsedTime(Date usedTime) { this.usedTime = usedTime; }
    public Date getCreateTime() { return createTime; }
    public void setCreateTime(Date createTime) { this.createTime = createTime; }
    public Date getUpdateTime() { return updateTime; }
    public void setUpdateTime(Date updateTime) { this.updateTime = updateTime; }
}
