package com.example.ecommerce.dto;

import com.example.ecommerce.entity.Order;
import com.example.ecommerce.entity.Payment;
import com.example.ecommerce.entity.Refund;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;

public class RefundView {
    private String refundNo;
    private Long orderId;
    private String orderNo;
    private String buyerUsername;
    private String paymentNo;
    private BigDecimal amount;
    private BigDecimal paymentAmount;
    private BigDecimal refundedAmount;
    private BigDecimal reservedAmount;
    private BigDecimal remainingAmount;
    private Integer status;
    private String statusText;
    private Integer refundType;
    private String refundTypeText;
    private boolean itemized;
    private List<RefundItemView> items = new ArrayList<>();
    private String returnRecipientName;
    private String returnPhone;
    private String returnAddress;
    private String returnShippingCompany;
    private String returnShippingNo;
    private Date returnShipTime;
    private Date returnReceiveTime;
    private String provider;
    private String reason;
    private String auditRemark;
    private boolean platformIntervened;
    private String platformReason;
    private Date platformTime;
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
        view.refundType = refund.getRefundType() == null ? 1 : refund.getRefundType();
        view.refundTypeText = view.refundType == 2 ? "退货退款" : "仅退款";
        view.itemized = Boolean.TRUE.equals(refund.getItemized());
        view.returnRecipientName = refund.getReturnRecipientName();
        view.returnPhone = refund.getReturnPhone();
        view.returnAddress = refund.getReturnAddress();
        view.returnShippingCompany = refund.getReturnShippingCompany();
        view.returnShippingNo = refund.getReturnShippingNo();
        view.returnShipTime = refund.getReturnShipTime();
        view.returnReceiveTime = refund.getReturnReceiveTime();
        view.provider = refund.getProvider();
        view.reason = refund.getReason();
        view.auditRemark = refund.getAuditRemark();
        view.platformIntervened = Boolean.TRUE.equals(refund.getPlatformIntervened());
        view.platformReason = refund.getPlatformReason();
        view.platformTime = refund.getPlatformTime();
        view.channelRefundNo = refund.getChannelRefundNo();
        view.applyTime = refund.getApplyTime();
        view.finishTime = refund.getFinishTime();
        return view;
    }

    public String getRefundNo() { return refundNo; }
    public Long getOrderId() { return orderId; }
    public String getOrderNo() { return orderNo; }
    public String getBuyerUsername() { return buyerUsername; }
    public void setBuyerUsername(String buyerUsername) { this.buyerUsername = buyerUsername; }
    public String getPaymentNo() { return paymentNo; }
    public BigDecimal getAmount() { return amount; }
    public BigDecimal getPaymentAmount() { return paymentAmount; }
    public BigDecimal getRefundedAmount() { return refundedAmount; }
    public BigDecimal getReservedAmount() { return reservedAmount; }
    public BigDecimal getRemainingAmount() { return remainingAmount; }
    public Integer getStatus() { return status; }
    public String getStatusText() { return statusText; }
    public Integer getRefundType() { return refundType; }
    public String getRefundTypeText() { return refundTypeText; }
    public boolean isItemized() { return itemized; }
    public List<RefundItemView> getItems() { return items; }
    public void setItems(List<RefundItemView> items) { this.items = items == null ? new ArrayList<>() : items; }
    public String getReturnRecipientName() { return returnRecipientName; }
    public String getReturnPhone() { return returnPhone; }
    public String getReturnAddress() { return returnAddress; }
    public String getReturnShippingCompany() { return returnShippingCompany; }
    public String getReturnShippingNo() { return returnShippingNo; }
    public Date getReturnShipTime() { return returnShipTime; }
    public Date getReturnReceiveTime() { return returnReceiveTime; }
    public String getProvider() { return provider; }
    public String getReason() { return reason; }
    public String getAuditRemark() { return auditRemark; }
    public boolean isPlatformIntervened() { return platformIntervened; }
    public String getPlatformReason() { return platformReason; }
    public Date getPlatformTime() { return platformTime; }
    public String getChannelRefundNo() { return channelRefundNo; }
    public Date getApplyTime() { return applyTime; }
    public Date getFinishTime() { return finishTime; }
}
