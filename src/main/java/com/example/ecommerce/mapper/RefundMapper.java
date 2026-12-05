package com.example.ecommerce.mapper;

import com.example.ecommerce.entity.Refund;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.math.BigDecimal;
import java.util.List;

@Mapper
public interface RefundMapper {
    Refund findByRefundNo(@Param("refundNo") String refundNo);

    Refund findByRefundNoForUpdate(@Param("refundNo") String refundNo);

    /** 查询支付单当前的在途退款单（待审批/退款中） */
    Refund findInflightByPaymentId(@Param("paymentId") Long paymentId);

    /** 待审批 + 退款中 + 退款成功的金额合计，即当前占用的可退额度 */
    BigDecimal sumReservedAmountByPaymentId(@Param("paymentId") Long paymentId);

    /** 已退款成功金额合计 */
    BigDecimal sumSuccessAmountByPaymentId(@Param("paymentId") Long paymentId);

    List<Refund> findByUserId(@Param("userId") Long userId);

    List<Refund> findAll();

    int countInflightByOrderId(@Param("orderId") Long orderId);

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
