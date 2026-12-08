package com.example.ecommerce.entity;

import java.io.Serializable;
import java.math.BigDecimal;
import java.util.Date;

public class Refund implements Serializable {
    private Long id;
    private String refundNo;
    private Long paymentId;
    private String paymentNo;
    private Long orderId;
    private Long userId;
    private String provider;
    private BigDecimal amount;
    private Integer status; // 0 待审批,1 退款中,2 成功,3 失败,4 拒绝,5 撤回,6 待退货,7 待收货
    private Integer refundType; // 1 仅退款，2 退货退款
    private Boolean itemized;
    private Boolean stockRestored;
    private String returnRecipientName;
    private String returnPhone;
    private String returnAddress;
    private String returnShippingCompany;
    private String returnShippingNo;
    private Date returnShipTime;
    private Date returnReceiveTime;
    private String reason;
    private String auditRemark;
    private Boolean platformIntervened;
    private String platformReason;
    private Date platformTime;
    private String channelTradeNo;
    private String channelRefundNo;
    private Date applyTime;
    private Date finishTime;
    private Date createTime;
    private Date updateTime;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public String getRefundNo() { return refundNo; }
    public void setRefundNo(String refundNo) { this.refundNo = refundNo; }

    public Long getPaymentId() { return paymentId; }
    public void setPaymentId(Long paymentId) { this.paymentId = paymentId; }

    public String getPaymentNo() { return paymentNo; }
    public void setPaymentNo(String paymentNo) { this.paymentNo = paymentNo; }

    public Long getOrderId() { return orderId; }
    public void setOrderId(Long orderId) { this.orderId = orderId; }

    public Long getUserId() { return userId; }
    public void setUserId(Long userId) { this.userId = userId; }

    public String getProvider() { return provider; }
    public void setProvider(String provider) { this.provider = provider; }

    public BigDecimal getAmount() { return amount; }
    public void setAmount(BigDecimal amount) { this.amount = amount; }

    public Integer getStatus() { return status; }
    public void setStatus(Integer status) { this.status = status; }

    public Integer getRefundType() { return refundType; }
    public void setRefundType(Integer refundType) { this.refundType = refundType; }
    public Boolean getItemized() { return itemized; }
    public void setItemized(Boolean itemized) { this.itemized = itemized; }
    public Boolean getStockRestored() { return stockRestored; }
    public void setStockRestored(Boolean stockRestored) { this.stockRestored = stockRestored; }
    public String getReturnRecipientName() { return returnRecipientName; }
    public void setReturnRecipientName(String returnRecipientName) { this.returnRecipientName = returnRecipientName; }
    public String getReturnPhone() { return returnPhone; }
    public void setReturnPhone(String returnPhone) { this.returnPhone = returnPhone; }
    public String getReturnAddress() { return returnAddress; }
    public void setReturnAddress(String returnAddress) { this.returnAddress = returnAddress; }
    public String getReturnShippingCompany() { return returnShippingCompany; }
    public void setReturnShippingCompany(String returnShippingCompany) { this.returnShippingCompany = returnShippingCompany; }
    public String getReturnShippingNo() { return returnShippingNo; }
    public void setReturnShippingNo(String returnShippingNo) { this.returnShippingNo = returnShippingNo; }
    public Date getReturnShipTime() { return returnShipTime; }
    public void setReturnShipTime(Date returnShipTime) { this.returnShipTime = returnShipTime; }
    public Date getReturnReceiveTime() { return returnReceiveTime; }
    public void setReturnReceiveTime(Date returnReceiveTime) { this.returnReceiveTime = returnReceiveTime; }

    public String getReason() { return reason; }
    public void setReason(String reason) { this.reason = reason; }

    public String getAuditRemark() { return auditRemark; }
    public void setAuditRemark(String auditRemark) { this.auditRemark = auditRemark; }

    public Boolean getPlatformIntervened() { return platformIntervened; }
    public void setPlatformIntervened(Boolean platformIntervened) { this.platformIntervened = platformIntervened; }
    public String getPlatformReason() { return platformReason; }
    public void setPlatformReason(String platformReason) { this.platformReason = platformReason; }
    public Date getPlatformTime() { return platformTime; }
    public void setPlatformTime(Date platformTime) { this.platformTime = platformTime; }

    public String getChannelTradeNo() { return channelTradeNo; }
    public void setChannelTradeNo(String channelTradeNo) { this.channelTradeNo = channelTradeNo; }

    public String getChannelRefundNo() { return channelRefundNo; }
    public void setChannelRefundNo(String channelRefundNo) { this.channelRefundNo = channelRefundNo; }

    public Date getApplyTime() { return applyTime; }
    public void setApplyTime(Date applyTime) { this.applyTime = applyTime; }

    public Date getFinishTime() { return finishTime; }
    public void setFinishTime(Date finishTime) { this.finishTime = finishTime; }

    public Date getCreateTime() { return createTime; }
    public void setCreateTime(Date createTime) { this.createTime = createTime; }

    public Date getUpdateTime() { return updateTime; }
    public void setUpdateTime(Date updateTime) { this.updateTime = updateTime; }
}
