package com.example.ecommerce.payment;

public class PaymentQueryResult {
    private final String tradeNo;
    private final String tradeStatus;
    private final String totalAmount;

    public PaymentQueryResult(String tradeNo, String tradeStatus, String totalAmount) {
        this.tradeNo = tradeNo;
        this.tradeStatus = tradeStatus;
        this.totalAmount = totalAmount;
    }

    public String getTradeNo() { return tradeNo; }
    public String getTradeStatus() { return tradeStatus; }
    public String getTotalAmount() { return totalAmount; }
}
