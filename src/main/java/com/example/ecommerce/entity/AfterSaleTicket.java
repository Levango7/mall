package com.example.ecommerce.entity;

import java.io.Serializable;
import java.util.Date;

/** 换货 / 维修售后工单，不涉及退款资金 */
public class AfterSaleTicket implements Serializable {
    private Long id;
    private String ticketNo;
    private Long orderId;
    private Long orderItemId;
    private Long userId;
    /** 3 换货，4 维修 */
    private Integer type;
    private Integer quantity;
    private String reason;
    /** 0 待处理，1 已同意，2 已拒绝，3 已完成，4 已取消 */
    private Integer status;
    private String auditRemark;
    private Boolean platformIntervened;
    private String platformReason;
    private Date platformTime;
    private Date auditTime;
    private Date completeTime;
    private Date createTime;
    private Date updateTime;

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public String getTicketNo() {
        return ticketNo;
    }

    public void setTicketNo(String ticketNo) {
        this.ticketNo = ticketNo;
    }

    public Long getOrderId() {
        return orderId;
    }

    public void setOrderId(Long orderId) {
        this.orderId = orderId;
    }

    public Long getOrderItemId() {
        return orderItemId;
    }

    public void setOrderItemId(Long orderItemId) {
        this.orderItemId = orderItemId;
    }

    public Long getUserId() {
        return userId;
    }

    public void setUserId(Long userId) {
        this.userId = userId;
    }

    public Integer getType() {
        return type;
    }

    public void setType(Integer type) {
        this.type = type;
    }

    public Integer getQuantity() {
        return quantity;
    }

    public void setQuantity(Integer quantity) {
        this.quantity = quantity;
    }

    public String getReason() {
        return reason;
    }

    public void setReason(String reason) {
        this.reason = reason;
    }

    public Integer getStatus() {
        return status;
    }

    public void setStatus(Integer status) {
        this.status = status;
    }

    public String getAuditRemark() {
        return auditRemark;
    }

    public void setAuditRemark(String auditRemark) {
        this.auditRemark = auditRemark;
    }

    public Boolean getPlatformIntervened() {
        return platformIntervened;
    }

    public void setPlatformIntervened(Boolean platformIntervened) {
        this.platformIntervened = platformIntervened;
    }

    public String getPlatformReason() {
        return platformReason;
    }

    public void setPlatformReason(String platformReason) {
        this.platformReason = platformReason;
    }

    public Date getPlatformTime() {
        return platformTime;
    }

    public void setPlatformTime(Date platformTime) {
        this.platformTime = platformTime;
    }

    public Date getAuditTime() {
        return auditTime;
    }

    public void setAuditTime(Date auditTime) {
        this.auditTime = auditTime;
    }

    public Date getCompleteTime() {
        return completeTime;
    }

    public void setCompleteTime(Date completeTime) {
        this.completeTime = completeTime;
    }

    public Date getCreateTime() {
        return createTime;
    }

    public void setCreateTime(Date createTime) {
        this.createTime = createTime;
    }

    public Date getUpdateTime() {
        return updateTime;
    }

    public void setUpdateTime(Date updateTime) {
        this.updateTime = updateTime;
    }
}
