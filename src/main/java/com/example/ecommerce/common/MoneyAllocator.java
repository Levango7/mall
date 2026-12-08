package com.example.ecommerce.common;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * 以“分”为单位的金额分摊工具。
 * 使用最大余数法，保证分摊合计等于目标金额，且不会超过各权重。
 */
public final class MoneyAllocator {
    private MoneyAllocator() {
    }

    public static long cents(BigDecimal amount) {
        if (amount == null) {
            return 0L;
        }
        return amount.setScale(2, RoundingMode.HALF_UP).movePointRight(2).longValueExact();
    }

    public static BigDecimal yuan(long cents) {
        return BigDecimal.valueOf(cents, 2);
    }

    /**
     * @param weights 每项非负权重（分），例如明细原价
     * @param totalCents 待分摊总额（分），不得为负或超过权重之和
     * @return 与 weights 顺序一致的分摊金额（分）
     */
    public static long[] allocate(List<Long> weights, long totalCents) {
        if (weights == null || weights.isEmpty()) {
            if (totalCents == 0L) {
                return new long[0];
            }
            throw new IllegalArgumentException("没有可分摊的明细");
        }
        long weightSum = 0L;
        for (Long weight : weights) {
            if (weight == null || weight < 0) {
                throw new IllegalArgumentException("分摊权重不能为负数");
            }
            weightSum += weight;
        }
        if (totalCents < 0 || totalCents > weightSum) {
            throw new IllegalArgumentException("待分摊金额超过可分摊总额");
        }

        long[] result = new long[weights.size()];
        if (totalCents == 0L || weightSum == 0L) {
            return result;
        }

        long baseSum = 0L;
        List<Remainder> remainders = new ArrayList<>();
        for (int i = 0; i < weights.size(); i++) {
            long weight = weights.get(i);
            BigDecimal exact = BigDecimal.valueOf(totalCents)
                    .multiply(BigDecimal.valueOf(weight))
                    .divide(BigDecimal.valueOf(weightSum), 12, RoundingMode.FLOOR);
            long base = exact.longValue();
            result[i] = base;
            baseSum += base;
            remainders.add(new Remainder(i, exact.subtract(BigDecimal.valueOf(base))));
        }

        long left = totalCents - baseSum;
        remainders.sort(Comparator.comparing((Remainder r) -> r.fraction).reversed()
                .thenComparingInt(r -> r.index));
        for (Remainder remainder : remainders) {
            if (left <= 0) {
                break;
            }
            // 理论上每项最多再分 1 分；同时不能超过该明细权重
            if (result[remainder.index] < weights.get(remainder.index)) {
                result[remainder.index]++;
                left--;
            }
        }
        if (left > 0) {
            throw new IllegalStateException("金额分摊尾差未能分配完毕");
        }
        return result;
    }

    private static final class Remainder {
        private final int index;
        private final BigDecimal fraction;

        private Remainder(int index, BigDecimal fraction) {
            this.index = index;
            this.fraction = fraction;
        }
    }
}
