package com.example.ecommerce.dto;

import java.util.Date;

/** 换货 / 维修工单展示视图，包含订单与商品快照信息 */
public class AfterSaleTicketView {
    private Long id;
    private String ticketNo;
    private Long orderId;
    private String orderNo;
    private Long orderItemId;
    private Long productId;
    private String productName;
    private String skuName;
    private Long userId;
    private String buyerUsername;
    private Integer type;
    private Integer quantity;
    private String reason;
    private Integer status;
    private String auditRemark;
    private boolean platformIntervened;
    private String platformReason;
    private Date platformTime;
    private Date auditTime;
    private Date completeTime;
    private Date createTime;
    private Date updateTime;

    public String getTypeText() {
        return AfterSaleTicketType.textOf(type);
    }

    public String getStatusText() {
        return AfterSaleTicketStatus.textOf(status);
    }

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

    public String getOrderNo() {
        return orderNo;
    }

    public void setOrderNo(String orderNo) {
        this.orderNo = orderNo;
    }

    public Long getOrderItemId() {
        return orderItemId;
    }

    public void setOrderItemId(Long orderItemId) {
        this.orderItemId = orderItemId;
    }

    public Long getProductId() {
        return productId;
    }

    public void setProductId(Long productId) {
        this.productId = productId;
    }

    public String getProductName() {
        return productName;
    }

    public void setProductName(String productName) {
        this.productName = productName;
    }

    public String getSkuName() {
        return skuName;
    }

    public void setSkuName(String skuName) {
        this.skuName = skuName;
    }

    public Long getUserId() {
        return userId;
    }

    public void setUserId(Long userId) {
        this.userId = userId;
    }

    public String getBuyerUsername() {
        return buyerUsername;
    }

    public void setBuyerUsername(String buyerUsername) {
        this.buyerUsername = buyerUsername;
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

    public boolean isPlatformIntervened() {
        return platformIntervened;
    }

    public void setPlatformIntervened(boolean platformIntervened) {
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
