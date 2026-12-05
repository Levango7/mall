package com.example.ecommerce.payment;

/**
 * 渠道退款查询结果。requestSuccess 仅表示查询请求成功；
 * refundStatus=REFUND_SUCCESS 才表示渠道确认该笔退款成功。
 */
public class RefundQueryResult {
    private final boolean requestSuccess;
    private final String refundStatus;
    private final String refundAmount;
    private final String tradeNo;
    private final String failureReason;

    private RefundQueryResult(boolean requestSuccess, String refundStatus, String refundAmount,
                              String tradeNo, String failureReason) {
        this.requestSuccess = requestSuccess;
        this.refundStatus = refundStatus;
        this.refundAmount = refundAmount;
        this.tradeNo = tradeNo;
        this.failureReason = failureReason;
    }

    public static RefundQueryResult queried(String refundStatus, String refundAmount, String tradeNo) {
        return new RefundQueryResult(true, refundStatus, refundAmount, tradeNo, null);
    }

    public static RefundQueryResult failure(String failureReason) {
        return new RefundQueryResult(false, null, null, null, failureReason);
    }

    public boolean isRequestSuccess() { return requestSuccess; }
    public String getRefundStatus() { return refundStatus; }
    public String getRefundAmount() { return refundAmount; }
    public String getTradeNo() { return tradeNo; }
    public String getFailureReason() { return failureReason; }

    public boolean isRefundSuccess() {
        return requestSuccess && "REFUND_SUCCESS".equalsIgnoreCase(refundStatus);
    }
}
