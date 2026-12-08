package com.example.ecommerce.dto;

/**
 * 支付回调处理结果。rejected 为 true 时回调接口返回 HTTP 400。
 */
public class PaymentNotifyResult {
    public static final String SUCCESS = "success";
    public static final String FAILURE = "failure";

    private final String reply;
    private final boolean rejected;
    private final boolean retryable;
    private final String processResult;

    private PaymentNotifyResult(String reply, boolean rejected, boolean retryable, String processResult) {
        this.reply = reply;
        this.rejected = rejected;
        this.retryable = retryable;
        this.processResult = processResult;
    }

    public static PaymentNotifyResult success() {
        return new PaymentNotifyResult(SUCCESS, false, false, "SUCCESS");
    }

    public static PaymentNotifyResult failure() {
        return new PaymentNotifyResult(FAILURE, false, false, "PROCESS_FAILURE");
    }

    public static PaymentNotifyResult retryableFailure(String processResult) {
        return new PaymentNotifyResult(FAILURE, false, true, processResult);
    }

    public static PaymentNotifyResult rejected() {
        return new PaymentNotifyResult(FAILURE, true, false, "SIGN_INVALID");
    }

    public static PaymentNotifyResult rejected(String processResult) {
        return new PaymentNotifyResult(FAILURE, true, false, processResult);
    }

    public String getReply() {
        return reply;
    }

    public boolean isRejected() {
        return rejected;
    }

    /** 新渠道业务处理失败需要返回 5xx，让渠道按策略重试；支付宝保持原有 200/failure。 */
    public boolean isRetryable() {
        return retryable;
    }

    public String getProcessResult() {
        return processResult;
    }
}
