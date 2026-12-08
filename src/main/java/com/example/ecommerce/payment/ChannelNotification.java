package com.example.ecommerce.payment;

/**
 * 渠道验签、解密后的统一事件。支付与退款必须使用不同事件类型，禁止互相误处理。
 */
public class ChannelNotification {
    public enum Type { PAYMENT, REFUND, IGNORED }

    private final Type type;
    private final String paymentNo;
    private final String refundNo;
    private final String appId;
    private final String mchId;
    private final String channelTradeNo;
    private final String channelRefundNo;
    private final String tradeState;
    private final String totalAmount;
    private final String refundAmount;
    private final String eventId;

    private ChannelNotification(Type type, String paymentNo, String refundNo, String appId, String mchId,
                                String channelTradeNo, String channelRefundNo, String tradeState,
                                String totalAmount, String refundAmount, String eventId) {
        this.type = type;
        this.paymentNo = paymentNo;
        this.refundNo = refundNo;
        this.appId = appId;
        this.mchId = mchId;
        this.channelTradeNo = channelTradeNo;
        this.channelRefundNo = channelRefundNo;
        this.tradeState = tradeState;
        this.totalAmount = totalAmount;
        this.refundAmount = refundAmount;
        this.eventId = eventId;
    }

    public static ChannelNotification payment(String paymentNo, String appId, String mchId,
                                               String tradeNo, String tradeState,
                                               String totalAmount, String eventId) {
        return new ChannelNotification(Type.PAYMENT, paymentNo, null, appId, mchId, tradeNo,
                null, tradeState, totalAmount, null, eventId);
    }

    public static ChannelNotification refund(String paymentNo, String refundNo, String appId, String mchId,
                                              String tradeNo, String channelRefundNo, String refundStatus,
                                              String refundAmount, String eventId) {
        return new ChannelNotification(Type.REFUND, paymentNo, refundNo, appId, mchId, tradeNo,
                channelRefundNo, refundStatus, null, refundAmount, eventId);
    }

    public static ChannelNotification ignored(String eventId) {
        return new ChannelNotification(Type.IGNORED, null, null, null, null,
                null, null, null, null, null, eventId);
    }

    public Type getType() { return type; }
    public String getPaymentNo() { return paymentNo; }
    public String getRefundNo() { return refundNo; }
    public String getAppId() { return appId; }
    public String getMchId() { return mchId; }
    public String getChannelTradeNo() { return channelTradeNo; }
    public String getChannelRefundNo() { return channelRefundNo; }
    public String getTradeState() { return tradeState; }
    public String getTotalAmount() { return totalAmount; }
    public String getRefundAmount() { return refundAmount; }
    public String getEventId() { return eventId; }
}
