package com.example.ecommerce.dto;

public final class RefundStatus {
    public static final int PENDING_AUDIT = 0;
    public static final int PROCESSING = 1;
    public static final int SUCCESS = 2;
    public static final int FAILED = 3;
    public static final int REJECTED = 4;
    public static final int CANCELLED = 5;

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
            default: return "未知状态";
        }
    }

    /** 是否仍占用"一个支付单只能有一个有效退款单"的额度 */
    public static boolean isActive(Integer status) {
        return status != null && (status == PENDING_AUDIT || status == PROCESSING || status == SUCCESS);
    }
}
