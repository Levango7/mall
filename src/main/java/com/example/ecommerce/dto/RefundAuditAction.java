package com.example.ecommerce.dto;

/** 售后审计动作，与 refund_audit_log.action 及数据库检查约束保持一致 */
public final class RefundAuditAction {
    public static final String APPLY = "APPLY";
    public static final String WITHDRAW = "WITHDRAW";
    public static final String APPROVE = "APPROVE";
    public static final String REJECT = "REJECT";
    public static final String RETURN_SHIP = "RETURN_SHIP";
    public static final String CONFIRM_RECEIPT = "CONFIRM_RECEIPT";
    public static final String CHANNEL_SUCCESS = "CHANNEL_SUCCESS";
    public static final String CHANNEL_FAIL = "CHANNEL_FAIL";
    public static final String MANUAL_HANDLE = "MANUAL_HANDLE";

    private RefundAuditAction() {
    }

    public static String textOf(String action) {
        if (action == null) {
            return "";
        }
        switch (action) {
            case APPLY: return "提交申请";
            case WITHDRAW: return "买家撤回";
            case APPROVE: return "同意售后";
            case REJECT: return "拒绝售后";
            case RETURN_SHIP: return "买家填写退货物流";
            case CONFIRM_RECEIPT: return "商家确认收货";
            case CHANNEL_SUCCESS: return "渠道退款成功";
            case CHANNEL_FAIL: return "渠道退款失败";
            case MANUAL_HANDLE: return "人工处理";
            default: return action;
        }
    }
}
