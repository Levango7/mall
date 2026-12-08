package com.example.ecommerce.entity;

import java.io.Serializable;
import java.util.Date;

/** 售后操作留痕，一次操作一条记录，只追加不改写 */
public class RefundAuditLog implements Serializable {
    private Long id;
    private Long refundId;
    private Long orderId;
    private String action; // APPLY/WITHDRAW/APPROVE/REJECT/RETURN_SHIP/CONFIRM_RECEIPT/CHANNEL_SUCCESS/CHANNEL_FAIL/MANUAL_HANDLE
    private Integer fromStatus;
    private Integer toStatus;
    private Long operatorId;
    private Integer operatorRole; // 0 买家，1 管理员，2 系统/渠道回调
    private String remark;
    private Date createTime;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public Long getRefundId() { return refundId; }
    public void setRefundId(Long refundId) { this.refundId = refundId; }
    public Long getOrderId() { return orderId; }
    public void setOrderId(Long orderId) { this.orderId = orderId; }
    public String getAction() { return action; }
    public void setAction(String action) { this.action = action; }
    public Integer getFromStatus() { return fromStatus; }
    public void setFromStatus(Integer fromStatus) { this.fromStatus = fromStatus; }
    public Integer getToStatus() { return toStatus; }
    public void setToStatus(Integer toStatus) { this.toStatus = toStatus; }
    public Long getOperatorId() { return operatorId; }
    public void setOperatorId(Long operatorId) { this.operatorId = operatorId; }
    public Integer getOperatorRole() { return operatorRole; }
    public void setOperatorRole(Integer operatorRole) { this.operatorRole = operatorRole; }
    public String getRemark() { return remark; }
    public void setRemark(String remark) { this.remark = remark; }
    public Date getCreateTime() { return createTime; }
    public void setCreateTime(Date createTime) { this.createTime = createTime; }
}
