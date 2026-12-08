package com.example.ecommerce.payment;

import java.math.BigDecimal;
import java.math.RoundingMode;

/** 支付金额单位转换：系统内部使用元，微信/抖音接口使用整数分。 */
public final class PaymentAmounts {
    private PaymentAmounts() {
    }

    public static long toFen(BigDecimal yuan) {
        if (yuan == null) {
            throw new IllegalArgumentException("支付金额不能为空");
        }
        BigDecimal scaled = yuan.setScale(2, RoundingMode.UNNECESSARY);
        BigDecimal fen = scaled.movePointRight(2);
        try {
            return fen.longValueExact();
        } catch (ArithmeticException ex) {
            throw new IllegalArgumentException("支付金额超出整数分范围", ex);
        }
    }

    public static String fromFen(long fen) {
        return BigDecimal.valueOf(fen, 2).toPlainString();
    }

    public static String fromFen(String fen) {
        if (fen == null || fen.trim().isEmpty()) {
            throw new IllegalArgumentException("渠道金额不能为空");
        }
        try {
            return fromFen(new BigDecimal(fen.trim()).longValueExact());
        } catch (NumberFormatException | ArithmeticException ex) {
            throw new IllegalArgumentException("渠道金额不是合法整数分", ex);
        }
    }
}
