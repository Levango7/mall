package com.example.ecommerce.dto;

public final class AfterSaleTicketStatus {
    public static final int PENDING = 0;
    public static final int APPROVED = 1;
    public static final int REJECTED = 2;
    public static final int COMPLETED = 3;
    public static final int CANCELLED = 4;

    private AfterSaleTicketStatus() {
    }

    public static String textOf(Integer status) {
        if (status == null) {
            return "未知状态";
        }
        switch (status) {
            case PENDING: return "待处理";
            case APPROVED: return "已同意";
            case REJECTED: return "已拒绝";
            case COMPLETED: return "已完成";
            case CANCELLED: return "已取消";
            default: return "未知状态";
        }
    }

    /** 待处理与已同意占用同一订单明细的申请资格 */
    public static boolean isActive(Integer status) {
        return status != null && (status == PENDING || status == APPROVED);
    }
}
