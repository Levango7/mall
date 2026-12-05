package com.example.ecommerce.dto;

public final class PaymentStatus {
    public static final int CREATED = 0;
    public static final int SUCCESS = 1;
    public static final int CLOSED = 2;
    public static final int ABNORMAL = 3;
    public static final int REFUNDED = 4;

    private PaymentStatus() {
    }

    public static String textOf(Integer status) {
        if (status == null) {
            return "未知状态";
        }
        switch (status) {
            case CREATED: return "待支付";
            case SUCCESS: return "支付成功";
            case CLOSED: return "已关闭";
            case ABNORMAL: return "异常待处理";
            case REFUNDED: return "已退款";
            default: return "未知状态";
        }
    }

    public static boolean isSuccess(Integer status) {
        return status != null && status == SUCCESS;
    }
}
