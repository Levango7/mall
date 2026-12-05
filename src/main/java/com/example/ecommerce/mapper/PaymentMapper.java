package com.example.ecommerce.mapper;

import com.example.ecommerce.entity.Payment;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface PaymentMapper {
    Payment findByPaymentNo(@Param("paymentNo") String paymentNo);

    Payment findByPaymentNoForUpdate(@Param("paymentNo") String paymentNo);

    Payment findByUserIdAndIdempotencyKey(@Param("userId") Long userId,
                                          @Param("idempotencyKey") String idempotencyKey);

    Payment findReusableByOrderId(@Param("orderId") Long orderId);

    /** 查询订单的成功支付单（一个订单最多一笔） */
    Payment findSuccessByOrderId(@Param("orderId") Long orderId);

    /** 申请退款时锁定订单对应的成功支付单；不存在时返回 null */
    Payment findSuccessByOrderIdForUpdate(@Param("orderId") Long orderId);

    void insert(Payment payment);

    int markSuccessIfCreated(@Param("paymentNo") String paymentNo,
                             @Param("channelTradeNo") String channelTradeNo);

    int markClosedIfCreated(@Param("paymentNo") String paymentNo);

    int markAbnormal(@Param("paymentNo") String paymentNo);

    int markAbnormalWithTradeNo(@Param("paymentNo") String paymentNo,
                                @Param("channelTradeNo") String channelTradeNo);

    int markRefundedIfSuccess(@Param("paymentNo") String paymentNo);

    int closePendingByOrderId(@Param("orderId") Long orderId);
}
