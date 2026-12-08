package com.example.ecommerce.payment;

public class PaymentQueryResult {
    private final String tradeNo;
    private final String tradeStatus;
    private final String totalAmount;
    private final String paymentNo;
    private final String appId;
    private final String mchId;

    public PaymentQueryResult(String tradeNo, String tradeStatus, String totalAmount) {
        this(tradeNo, tradeStatus, totalAmount, null, null, null);
    }

    public PaymentQueryResult(String tradeNo, String tradeStatus, String totalAmount,
                              String paymentNo, String appId, String mchId) {
        this.tradeNo = tradeNo;
        this.tradeStatus = tradeStatus;
        this.totalAmount = totalAmount;
        this.paymentNo = paymentNo;
        this.appId = appId;
        this.mchId = mchId;
    }

    public String getTradeNo() { return tradeNo; }
    public String getTradeStatus() { return tradeStatus; }
    public String getTotalAmount() { return totalAmount; }
    public String getPaymentNo() { return paymentNo; }
    public String getAppId() { return appId; }
    public String getMchId() { return mchId; }
}
