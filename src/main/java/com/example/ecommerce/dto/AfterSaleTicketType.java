package com.example.ecommerce.dto;

public final class AfterSaleTicketType {
    public static final int EXCHANGE = 3;
    public static final int REPAIR = 4;

    private AfterSaleTicketType() {
    }

    public static String textOf(Integer type) {
        if (type == null) {
            return "未知类型";
        }
        switch (type) {
            case EXCHANGE: return "换货";
            case REPAIR: return "维修";
            default: return "未知类型";
        }
    }

    public static boolean isSupported(Integer type) {
        return type != null && (type == EXCHANGE || type == REPAIR);
    }
}
