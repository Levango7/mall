package com.example.ecommerce.payment;

import java.math.BigDecimal;

/**
 * 渠道退款请求。refundNo 作为商户退款单号（支付宝 out_request_no），同一单号重复调用是幂等的。
 */
public class RefundCommand {
    private final String paymentNo;
    private final String channelTradeNo;
    private final String refundNo;
    private final BigDecimal amount;
    private final String reason;

    public RefundCommand(String paymentNo, String channelTradeNo, String refundNo,
                         BigDecimal amount, String reason) {
        this.paymentNo = paymentNo;
        this.channelTradeNo = channelTradeNo;
        this.refundNo = refundNo;
        this.amount = amount;
        this.reason = reason;
    }

    public String getPaymentNo() { return paymentNo; }
    public String getChannelTradeNo() { return channelTradeNo; }
    public String getRefundNo() { return refundNo; }
    public BigDecimal getAmount() { return amount; }
    public String getReason() { return reason; }
}
