package com.example.ecommerce.dto;

/**
 * 支付回调处理结果。rejected 为 true 时回调接口返回 HTTP 400。
 */
public class PaymentNotifyResult {
    public static final String SUCCESS = "success";
    public static final String FAILURE = "failure";

    private final String reply;
    private final boolean rejected;

    private PaymentNotifyResult(String reply, boolean rejected) {
        this.reply = reply;
        this.rejected = rejected;
    }

    public static PaymentNotifyResult success() {
        return new PaymentNotifyResult(SUCCESS, false);
    }

    public static PaymentNotifyResult failure() {
        return new PaymentNotifyResult(FAILURE, false);
    }

    public static PaymentNotifyResult rejected() {
        return new PaymentNotifyResult(FAILURE, true);
    }

    public String getReply() {
        return reply;
    }

    public boolean isRejected() {
        return rejected;
    }
}
