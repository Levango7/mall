package com.example.ecommerce.payment;

import java.math.BigDecimal;

/**
 * 渠道退款请求。refundNo 作为商户退款单号，同一单号重复调用是幂等的。
 */
public class RefundCommand {
    private final String paymentNo;
    private final String channelTradeNo;
    private final String refundNo;
    private final BigDecimal amount;
    private final BigDecimal totalAmount;
    private final String reason;

    public RefundCommand(String paymentNo, String channelTradeNo, String refundNo,
                         BigDecimal amount, String reason) {
        this(paymentNo, channelTradeNo, refundNo, amount, amount, reason);
    }

    public RefundCommand(String paymentNo, String channelTradeNo, String refundNo,
                         BigDecimal amount, BigDecimal totalAmount, String reason) {
        this.paymentNo = paymentNo;
        this.channelTradeNo = channelTradeNo;
        this.refundNo = refundNo;
        this.amount = amount;
        this.totalAmount = totalAmount == null ? amount : totalAmount;
        this.reason = reason;
    }

    public String getPaymentNo() { return paymentNo; }
    public String getChannelTradeNo() { return channelTradeNo; }
    public String getRefundNo() { return refundNo; }
    public BigDecimal getAmount() { return amount; }
    public BigDecimal getTotalAmount() { return totalAmount; }
    public String getReason() { return reason; }
}
