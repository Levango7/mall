package com.example.ecommerce.dto;

import java.math.BigDecimal;

/**
 * 单个支付渠道的收款/退款汇总。
 */
public class PaymentProviderSummary {
    private String provider;
    private int paidCount;
    private BigDecimal paidAmount = BigDecimal.ZERO;
    private int refundedCount;
    private BigDecimal refundedAmount = BigDecimal.ZERO;

    public String getProvider() { return provider; }
    public void setProvider(String provider) { this.provider = provider; }
    public int getPaidCount() { return paidCount; }
    public void setPaidCount(int paidCount) { this.paidCount = paidCount; }
    public BigDecimal getPaidAmount() { return paidAmount; }
    public void setPaidAmount(BigDecimal paidAmount) { this.paidAmount = paidAmount; }
    public int getRefundedCount() { return refundedCount; }
    public void setRefundedCount(int refundedCount) { this.refundedCount = refundedCount; }
    public BigDecimal getRefundedAmount() { return refundedAmount; }
    public void setRefundedAmount(BigDecimal refundedAmount) { this.refundedAmount = refundedAmount; }
}
