package com.example.ecommerce.payment;

/**
 * 渠道退款结果。退款接口为同步返回，成功即代表渠道已受理退款。
 */
public class RefundResult {
    public enum Outcome {
        /** 渠道明确确认资金已变化 */
        SUCCESS,
        /** 渠道明确拒绝，可释放额度并允许重新申请 */
        FAILED,
        /** 超时、系统错误或资金状态未确认，必须保持退款中并查单 */
        UNKNOWN
    }

    private final Outcome outcome;
    private final String channelRefundNo;
    private final String failureReason;

    private RefundResult(Outcome outcome, String channelRefundNo, String failureReason) {
        this.outcome = outcome;
        this.channelRefundNo = channelRefundNo;
        this.failureReason = failureReason;
    }

    public static RefundResult success(String channelRefundNo) {
        return new RefundResult(Outcome.SUCCESS, channelRefundNo, null);
    }

    public static RefundResult failure(String failureReason) {
        return new RefundResult(Outcome.FAILED, null, failureReason);
    }

    public static RefundResult unknown(String reason) {
        return new RefundResult(Outcome.UNKNOWN, null, reason);
    }

    public Outcome getOutcome() { return outcome; }
    public boolean isSuccess() { return outcome == Outcome.SUCCESS; }
    public boolean isUnknown() { return outcome == Outcome.UNKNOWN; }
    public String getChannelRefundNo() { return channelRefundNo; }
    public String getFailureReason() { return failureReason; }
}
