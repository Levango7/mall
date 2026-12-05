package com.example.ecommerce.dto;

import com.example.ecommerce.entity.Order;
import com.example.ecommerce.entity.Payment;
import com.example.ecommerce.entity.Refund;

import java.math.BigDecimal;
import java.util.Date;

public class RefundView {
    private String refundNo;
    private Long orderId;
    private String orderNo;
    private String paymentNo;
    private BigDecimal amount;
    private BigDecimal paymentAmount;
    private BigDecimal refundedAmount;
    private BigDecimal reservedAmount;
    private BigDecimal remainingAmount;
    private Integer status;
    private String statusText;
    private String provider;
    private String reason;
    private String auditRemark;
    private String channelRefundNo;
    private Date applyTime;
    private Date finishTime;

    public static RefundView from(Refund refund, Order order, Payment payment,
                                  BigDecimal refundedAmount, BigDecimal reservedAmount) {
        RefundView view = new RefundView();
        view.refundNo = refund.getRefundNo();
        view.orderId = refund.getOrderId();
        view.orderNo = order == null ? null : order.getOrderNo();
        view.paymentNo = refund.getPaymentNo();
        view.amount = refund.getAmount();
        view.paymentAmount = payment == null ? null : payment.getAmount();
        view.refundedAmount = refundedAmount == null ? BigDecimal.ZERO : refundedAmount;
        view.reservedAmount = reservedAmount == null ? BigDecimal.ZERO : reservedAmount;
        view.remainingAmount = payment == null || payment.getAmount() == null
                ? null : payment.getAmount().subtract(view.reservedAmount);
        view.status = refund.getStatus();
        view.statusText = RefundStatus.textOf(refund.getStatus());
        view.provider = refund.getProvider();
        view.reason = refund.getReason();
        view.auditRemark = refund.getAuditRemark();
        view.channelRefundNo = refund.getChannelRefundNo();
        view.applyTime = refund.getApplyTime();
        view.finishTime = refund.getFinishTime();
        return view;
    }

    public String getRefundNo() { return refundNo; }
    public Long getOrderId() { return orderId; }
    public String getOrderNo() { return orderNo; }
    public String getPaymentNo() { return paymentNo; }
    public BigDecimal getAmount() { return amount; }
    public BigDecimal getPaymentAmount() { return paymentAmount; }
    public BigDecimal getRefundedAmount() { return refundedAmount; }
    public BigDecimal getReservedAmount() { return reservedAmount; }
    public BigDecimal getRemainingAmount() { return remainingAmount; }
    public Integer getStatus() { return status; }
    public String getStatusText() { return statusText; }
    public String getProvider() { return provider; }
    public String getReason() { return reason; }
    public String getAuditRemark() { return auditRemark; }
    public String getChannelRefundNo() { return channelRefundNo; }
    public Date getApplyTime() { return applyTime; }
    public Date getFinishTime() { return finishTime; }
}
