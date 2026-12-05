package com.example.ecommerce.mapper;

import com.example.ecommerce.entity.Refund;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

@Mapper
public interface RefundMapper {
    Refund findByRefundNo(@Param("refundNo") String refundNo);

    Refund findByRefundNoForUpdate(@Param("refundNo") String refundNo);

    /** 查询支付单当前的有效退款单（待审批/退款中/退款成功） */
    Refund findActiveByPaymentId(@Param("paymentId") Long paymentId);

    List<Refund> findByUserId(@Param("userId") Long userId);

    List<Refund> findAll();

    int countActiveByOrderId(@Param("orderId") Long orderId);

    void insert(Refund refund);

    int markProcessingIfPending(@Param("refundNo") String refundNo,
                                 @Param("auditRemark") String auditRemark);

    int markSuccessIfProcessing(@Param("refundNo") String refundNo,
                                @Param("channelRefundNo") String channelRefundNo,
                                @Param("channelTradeNo") String channelTradeNo);

    int markFailedIfProcessing(@Param("refundNo") String refundNo,
                               @Param("auditRemark") String auditRemark);

    int markRejectedIfPending(@Param("refundNo") String refundNo,
                              @Param("auditRemark") String auditRemark);

    int markCancelledIfPending(@Param("refundNo") String refundNo);
}
