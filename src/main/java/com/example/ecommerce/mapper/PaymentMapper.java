package com.example.ecommerce.mapper;

import com.example.ecommerce.entity.Payment;
import com.example.ecommerce.dto.PaymentOpsView;
import com.example.ecommerce.dto.PaymentProviderSummary;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.Collection;
import java.util.Date;
import java.util.List;

@Mapper
public interface PaymentMapper {
    Payment findByPaymentNo(@Param("paymentNo") String paymentNo);

    List<Payment> findByPaymentNos(@Param("paymentNos") Collection<String> paymentNos);

    Payment findByPaymentNoForUpdate(@Param("paymentNo") String paymentNo);

    Payment findByUserIdAndIdempotencyKey(@Param("userId") Long userId,
                                          @Param("idempotencyKey") String idempotencyKey);

    Payment findReusableByOrderId(@Param("orderId") Long orderId);

    /** 批量查询多个订单当前可用的待支付单，便于订单列表一次性组装支付信息 */
    List<Payment> findReusableByOrderIds(@Param("orderIds") Collection<Long> orderIds);

    /** 查询订单的成功支付单（一个订单最多一笔） */
    Payment findSuccessByOrderId(@Param("orderId") Long orderId);

    /** 批量查询多个订单的成功支付单 */
    List<Payment> findSuccessByOrderIds(@Param("orderIds") Collection<Long> orderIds);

    /** 申请退款时锁定订单对应的成功支付单；不存在时返回 null */
    Payment findSuccessByOrderIdForUpdate(@Param("orderId") Long orderId);

    void insert(Payment payment);

    int markSuccessIfCreated(@Param("paymentNo") String paymentNo,
                             @Param("channelTradeNo") String channelTradeNo);

    int markClosedIfCreated(@Param("paymentNo") String paymentNo);

    int markAbnormal(@Param("paymentNo") String paymentNo);

    int markAbnormalWithTradeNo(@Param("paymentNo") String paymentNo,
                                @Param("channelTradeNo") String channelTradeNo);

    /** 仅当仍为待支付时标记异常并保存渠道流水号，避免覆盖已有终态。 */
    int markAbnormalIfCreatedWithTradeNo(@Param("paymentNo") String paymentNo,
                                         @Param("channelTradeNo") String channelTradeNo);

    int markRefundedIfSuccess(@Param("paymentNo") String paymentNo);

    int closePendingByOrderId(@Param("orderId") Long orderId);

    /** 支付运营列表：按状态/渠道/关键字筛选，按创建时间倒序 */
    List<PaymentOpsView> findOps(@Param("status") Integer status,
                                 @Param("provider") String provider,
                                 @Param("keyword") String keyword,
                                 @Param("limit") int limit);

    PaymentOpsView findOpsByPaymentNo(@Param("paymentNo") String paymentNo);

    /** 仅允许把未处理的异常支付单标记为已处理 */
    int markReviewed(@Param("paymentNo") String paymentNo,
                     @Param("remark") String remark,
                     @Param("reviewedBy") Long reviewedBy);

    List<PaymentProviderSummary> summarizePaid(@Param("from") Date from, @Param("to") Date to);

    List<PaymentProviderSummary> summarizeRefunded(@Param("from") Date from, @Param("to") Date to);

    int countAbnormalBetween(@Param("from") Date from, @Param("to") Date to);

    int countPendingReview();
}
