package com.example.ecommerce.mapper;

import com.example.ecommerce.entity.Refund;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.math.BigDecimal;
import java.util.Collection;
import java.util.List;

@Mapper
public interface RefundMapper {
    Refund findByRefundNo(@Param("refundNo") String refundNo);

    Refund findByRefundNoForUpdate(@Param("refundNo") String refundNo);

    /** 查询支付单当前的在途退款单（待审批/退款中） */
    Refund findInflightByPaymentId(@Param("paymentId") Long paymentId);

    /** 待审批/退款中/待退货/待收货/退款成功的金额合计，即当前占用的可退额度 */
    BigDecimal sumReservedAmountByPaymentId(@Param("paymentId") Long paymentId);

    /** 已退款成功金额合计 */
    BigDecimal sumSuccessAmountByPaymentId(@Param("paymentId") Long paymentId);

    /** 批量统计多个支付单的占用额度（paymentId -> amount） */
    List<java.util.Map<String, Object>> sumReservedAmountsByPaymentIds(
            @Param("paymentIds") Collection<Long> paymentIds);

    /** 批量统计多个支付单的已成功退款金额（paymentId -> amount） */
    List<java.util.Map<String, Object>> sumSuccessAmountsByPaymentIds(
            @Param("paymentIds") Collection<Long> paymentIds);

    List<Refund> findByUserId(@Param("userId") Long userId);

    List<Refund> findAll();

    int countInflightByOrderId(@Param("orderId") Long orderId);

    /** 按退款单状态统计数量，用于管理端经营概览 */
    long countByStatus(@Param("status") int status);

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

    int markPlatformIntervened(@Param("refundNo") String refundNo,
                               @Param("reason") String reason);

    int markWaitingReturnIfPending(@Param("refundNo") String refundNo,
                                  @Param("auditRemark") String auditRemark,
                                  @Param("recipientName") String recipientName,
                                  @Param("recipientPhone") String recipientPhone,
                                  @Param("returnAddress") String returnAddress);

    int markReturnShippedIfWaiting(@Param("refundNo") String refundNo,
                                   @Param("shippingCompany") String shippingCompany,
                                   @Param("shippingNo") String shippingNo);

    int markReturnReceivedIfWaiting(@Param("refundNo") String refundNo);

    int markStockRestoredIfNot(@Param("id") Long id);

    /** 首笔退款申请后固定订单退款模式；仅 NULL 可更新 */
    int updateRefundModeIfAbsent(@Param("orderId") Long orderId, @Param("refundMode") int refundMode);
}
