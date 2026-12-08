package com.example.ecommerce.dto;

import java.math.BigDecimal;
import java.util.Collections;
import java.util.Date;
import java.util.List;

/**
 * 支付对账汇总：时间范围内的收款、退款与异常单数量。
 */
public class PaymentSummaryView {
    private Date from;
    private Date to;
    private int paidCount;
    private BigDecimal paidAmount = BigDecimal.ZERO;
    private int refundedCount;
    private BigDecimal refundedAmount = BigDecimal.ZERO;
    private int abnormalCount;
    private int pendingReviewCount;
    private List<PaymentProviderSummary> providers = Collections.emptyList();

    public Date getFrom() { return from; }
    public void setFrom(Date from) { this.from = from; }
    public Date getTo() { return to; }
    public void setTo(Date to) { this.to = to; }
    public int getPaidCount() { return paidCount; }
    public void setPaidCount(int paidCount) { this.paidCount = paidCount; }
    public BigDecimal getPaidAmount() { return paidAmount; }
    public void setPaidAmount(BigDecimal paidAmount) { this.paidAmount = paidAmount; }
    public int getRefundedCount() { return refundedCount; }
    public void setRefundedCount(int refundedCount) { this.refundedCount = refundedCount; }
    public BigDecimal getRefundedAmount() { return refundedAmount; }
    public void setRefundedAmount(BigDecimal refundedAmount) { this.refundedAmount = refundedAmount; }
    public int getAbnormalCount() { return abnormalCount; }
    public void setAbnormalCount(int abnormalCount) { this.abnormalCount = abnormalCount; }
    public int getPendingReviewCount() { return pendingReviewCount; }
    public void setPendingReviewCount(int pendingReviewCount) { this.pendingReviewCount = pendingReviewCount; }
    public List<PaymentProviderSummary> getProviders() { return providers; }
    public void setProviders(List<PaymentProviderSummary> providers) {
        this.providers = providers == null ? Collections.emptyList() : providers;
    }
}
