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

    void insert(Payment payment);

    int markSuccessIfCreated(@Param("paymentNo") String paymentNo,
                             @Param("channelTradeNo") String channelTradeNo);

    int markClosedIfCreated(@Param("paymentNo") String paymentNo);

    int markAbnormal(@Param("paymentNo") String paymentNo);

    int closePendingByOrderId(@Param("orderId") Long orderId);
}
