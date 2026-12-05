package com.example.ecommerce.payment;

/**
 * 渠道退款结果。退款接口为同步返回，成功即代表渠道已受理退款。
 */
public class RefundResult {
    private final boolean success;
    private final String channelRefundNo;
    private final String failureReason;

    private RefundResult(boolean success, String channelRefundNo, String failureReason) {
        this.success = success;
        this.channelRefundNo = channelRefundNo;
        this.failureReason = failureReason;
    }

    public static RefundResult success(String channelRefundNo) {
        return new RefundResult(true, channelRefundNo, null);
    }

    public static RefundResult failure(String failureReason) {
        return new RefundResult(false, null, failureReason);
    }

    public boolean isSuccess() { return success; }
    public String getChannelRefundNo() { return channelRefundNo; }
    public String getFailureReason() { return failureReason; }
}
