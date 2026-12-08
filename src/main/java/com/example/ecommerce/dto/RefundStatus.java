package com.example.ecommerce.dto;

public final class RefundStatus {
    public static final int PENDING_AUDIT = 0;
    public static final int PROCESSING = 1;
    public static final int SUCCESS = 2;
    public static final int FAILED = 3;
    public static final int REJECTED = 4;
    public static final int CANCELLED = 5;
    /** 退货退款：管理员已同意，等待买家寄回 */
    public static final int WAITING_RETURN = 6;
    /** 买家已填退货物流，等待商家确认收货 */
    public static final int WAITING_RECEIPT = 7;

    private RefundStatus() {
    }

    public static String textOf(Integer status) {
        if (status == null) {
            return "未知状态";
        }
        switch (status) {
            case PENDING_AUDIT: return "待审批";
            case PROCESSING: return "退款中";
            case SUCCESS: return "退款成功";
            case FAILED: return "退款失败";
            case REJECTED: return "已拒绝";
            case CANCELLED: return "已撤回";
            case WAITING_RETURN: return "待买家退货";
            case WAITING_RECEIPT: return "待商家收货";
            default: return "未知状态";
        }
    }

    /** 是否仍占用"一个支付单只能有一个有效退款单"的额度 */
    public static boolean isActive(Integer status) {
        return status != null && (status == PENDING_AUDIT || status == PROCESSING
                || status == SUCCESS || status == WAITING_RETURN || status == WAITING_RECEIPT);
    }

    /** 是否占用同一支付单唯一在途售后额度 */
    public static boolean isInflight(Integer status) {
        return status != null && (status == PENDING_AUDIT || status == PROCESSING
                || status == WAITING_RETURN || status == WAITING_RECEIPT);
    }
}
