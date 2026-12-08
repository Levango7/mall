package com.example.ecommerce.dto;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;

/** 订单当前售后资格与可退明细 */
public class RefundableOrderView {
    private Long orderId;
    private String orderNo;
    private Integer status;
    private String statusText;
    private boolean refundable;
    private String reason;
    private Integer refundMode;
    private boolean amountMode;
    private boolean allowsOnlyRefund;
    private boolean allowsReturnRefund;
    private boolean hasInflight;
    private Date deadline;
    private BigDecimal remainingAmount;
    private List<OrderItemView> items = new ArrayList<>();

    public Long getOrderId() { return orderId; }
    public void setOrderId(Long orderId) { this.orderId = orderId; }
    public String getOrderNo() { return orderNo; }
    public void setOrderNo(String orderNo) { this.orderNo = orderNo; }
    public Integer getStatus() { return status; }
    public void setStatus(Integer status) { this.status = status; }
    public String getStatusText() { return statusText; }
    public void setStatusText(String statusText) { this.statusText = statusText; }
    public boolean isRefundable() { return refundable; }
    public void setRefundable(boolean refundable) { this.refundable = refundable; }
    public String getReason() { return reason; }
    public void setReason(String reason) { this.reason = reason; }
    public Integer getRefundMode() { return refundMode; }
    public void setRefundMode(Integer refundMode) { this.refundMode = refundMode; }
    public boolean isAmountMode() { return amountMode; }
    public void setAmountMode(boolean amountMode) { this.amountMode = amountMode; }
    public boolean isAllowsOnlyRefund() { return allowsOnlyRefund; }
    public void setAllowsOnlyRefund(boolean allowsOnlyRefund) { this.allowsOnlyRefund = allowsOnlyRefund; }
    public boolean isAllowsReturnRefund() { return allowsReturnRefund; }
    public void setAllowsReturnRefund(boolean allowsReturnRefund) { this.allowsReturnRefund = allowsReturnRefund; }
    public boolean isHasInflight() { return hasInflight; }
    public void setHasInflight(boolean hasInflight) { this.hasInflight = hasInflight; }
    public Date getDeadline() { return deadline; }
    public void setDeadline(Date deadline) { this.deadline = deadline; }
    public BigDecimal getRemainingAmount() { return remainingAmount; }
    public void setRemainingAmount(BigDecimal remainingAmount) { this.remainingAmount = remainingAmount; }
    public List<OrderItemView> getItems() { return items; }
    public void setItems(List<OrderItemView> items) { this.items = items; }
}
