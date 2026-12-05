package com.example.ecommerce.dto;

import com.example.ecommerce.common.BusinessException;

public final class OrderStatus {
    public static final int PENDING_PAYMENT = 0;
    public static final int PAID = 1;
    public static final int SHIPPED = 2;
    public static final int COMPLETED = 3;
    public static final int CANCELLED = 4;
    public static final int REFUNDED = 5;

    private OrderStatus() {
    }

    public static String textOf(Integer status) {
        if (status == null) {
            return "未知状态";
        }
        switch (status) {
            case PENDING_PAYMENT: return "待支付";
            case PAID: return "已支付";
            case SHIPPED: return "已发货";
            case COMPLETED: return "已完成";
            case CANCELLED: return "已取消";
            case REFUNDED: return "已退款";
            default: return "未知状态";
        }
    }

    public static Transition transitionFor(String action, int currentStatus, boolean admin) {
        String normalized = action == null ? "" : action.trim().toUpperCase();
        if ("SHIP".equals(normalized)) {
            if (!admin) {
                throw BusinessException.forbidden("只有管理员可以发货");
            }
            if (currentStatus != PAID) {
                throw conflict("只有已支付订单可以发货");
            }
            return new Transition(normalized, SHIPPED);
        }
        if (admin) {
            throw BusinessException.forbidden("管理员不能执行买家操作");
        }
        switch (normalized) {
            case "CANCEL":
                if (currentStatus != PENDING_PAYMENT) {
                    throw conflict("只有待支付订单可以取消");
                }
                return new Transition(normalized, CANCELLED);
            case "CONFIRM":
                if (currentStatus != SHIPPED) {
                    throw conflict("只有已发货订单可以确认收货");
                }
                return new Transition(normalized, COMPLETED);
            default:
                throw BusinessException.badRequest("不支持的订单操作");
        }
    }

    public static final class Transition {
        private final String action;
        private final int targetStatus;

        private Transition(String action, int targetStatus) {
            this.action = action;
            this.targetStatus = targetStatus;
        }

        public String getAction() {
            return action;
        }

        public int getTargetStatus() {
            return targetStatus;
        }
    }

    public static boolean isPending(Integer status) {
        return status != null && status == PENDING_PAYMENT;
    }

    /** 已付款且尚未退款的订单可以申请退款 */
    public static boolean isRefundable(Integer status) {
        return status != null && (status == PAID || status == SHIPPED || status == COMPLETED);
    }

    private static BusinessException conflict(String message) {
        return BusinessException.conflict("INVALID_ORDER_TRANSITION", message);
    }
}
