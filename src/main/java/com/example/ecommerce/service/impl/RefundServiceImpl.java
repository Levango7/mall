package com.example.ecommerce.service.impl;

import com.example.ecommerce.common.BusinessException;
import com.example.ecommerce.dto.OrderStatus;
import com.example.ecommerce.dto.RefundApplyRequest;
import com.example.ecommerce.dto.RefundStatus;
import com.example.ecommerce.dto.RefundView;
import com.example.ecommerce.entity.Order;
import com.example.ecommerce.entity.OrderItem;
import com.example.ecommerce.entity.Payment;
import com.example.ecommerce.entity.Refund;
import com.example.ecommerce.mapper.OrderItemMapper;
import com.example.ecommerce.mapper.OrderMapper;
import com.example.ecommerce.mapper.PaymentMapper;
import com.example.ecommerce.mapper.ProductMapper;
import com.example.ecommerce.mapper.RefundMapper;
import com.example.ecommerce.payment.PaymentGateway;
import com.example.ecommerce.payment.RefundCommand;
import com.example.ecommerce.payment.RefundQueryResult;
import com.example.ecommerce.payment.RefundResult;
import com.example.ecommerce.service.RefundService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
public class RefundServiceImpl implements RefundService {
    private static final Logger log = LoggerFactory.getLogger(RefundServiceImpl.class);
    private static final String DEFAULT_REASON = "买家申请退款";

    private final RefundMapper refundMapper;
    private final PaymentMapper paymentMapper;
    private final OrderMapper orderMapper;
    private final OrderItemMapper orderItemMapper;
    private final ProductMapper productMapper;
    private final PaymentGateway gateway;
    private final TransactionTemplate transactionTemplate;

    public RefundServiceImpl(RefundMapper refundMapper, PaymentMapper paymentMapper,
                             OrderMapper orderMapper, OrderItemMapper orderItemMapper,
                             ProductMapper productMapper, PaymentGateway gateway,
                             PlatformTransactionManager transactionManager) {
        this.refundMapper = refundMapper;
        this.paymentMapper = paymentMapper;
        this.orderMapper = orderMapper;
        this.orderItemMapper = orderItemMapper;
        this.productMapper = productMapper;
        this.gateway = gateway;
        this.transactionTemplate = new TransactionTemplate(transactionManager);
    }

    @Override
    public RefundView apply(Long userId, RefundApplyRequest request) {
        Order order = orderMapper.findByUserIdAndId(userId, request.getOrderId());
        if (order == null) {
            throw BusinessException.notFound("订单不存在或无权访问");
        }
        if (!OrderStatus.isRefundable(order.getStatus())) {
            throw BusinessException.conflict("ORDER_NOT_REFUNDABLE", "只有已支付、已发货或已完成订单可以申请退款");
        }

        Refund refund = transactionTemplate.execute(status -> {
            // 统一加锁顺序：订单 -> 支付单 -> 退款单
            Order lockedOrder = orderMapper.findByIdForUpdate(order.getId());
            if (lockedOrder == null || !OrderStatus.isRefundable(lockedOrder.getStatus())) {
                throw BusinessException.conflict("ORDER_NOT_REFUNDABLE", "订单状态已变化，当前不可退款");
            }
            // 锁定支付单，串行化同一支付单的申请与最终累计额度校验
            Payment payment = paymentMapper.findSuccessByOrderIdForUpdate(order.getId());
            if (payment == null) {
                throw BusinessException.conflict("PAYMENT_NOT_REFUNDABLE", "订单没有可退款的支付记录");
            }
            if (refundMapper.findInflightByPaymentId(payment.getId()) != null) {
                throw BusinessException.conflict("REFUND_IN_PROGRESS", "该订单已有待审批或退款中的退款单");
            }
            BigDecimal reserved = money(refundMapper.sumReservedAmountByPaymentId(payment.getId()));
            BigDecimal remaining = money(payment.getAmount()).subtract(reserved);
            BigDecimal requested = request.getAmount().setScale(2, RoundingMode.UNNECESSARY);
            if (requested.compareTo(remaining) > 0) {
                throw BusinessException.conflict("REFUND_AMOUNT_EXCEEDED",
                        "退款金额超过剩余可退金额 " + remaining.toPlainString());
            }

            Refund created = new Refund();
            created.setRefundNo(generateRefundNo());
            created.setPaymentId(payment.getId());
            created.setPaymentNo(payment.getPaymentNo());
            created.setOrderId(order.getId());
            created.setUserId(userId);
            created.setProvider(payment.getProvider());
            created.setAmount(requested);
            created.setStatus(RefundStatus.PENDING_AUDIT);
            created.setReason(trimOrDefault(request.getReason(), DEFAULT_REASON));
            created.setChannelTradeNo(payment.getChannelTradeNo());
            try {
                refundMapper.insert(created);
            } catch (DuplicateKeyException ex) {
                throw BusinessException.conflict("REFUND_IN_PROGRESS", "该订单已有待审批或退款中的退款单");
            }
            return created;
        });
        if (refund == null) {
            throw new IllegalStateException("退款申请事务未返回结果");
        }
        log.info("Refund applied: refundNo={}, orderId={}, amount={}",
                refund.getRefundNo(), order.getId(), refund.getAmount());
        return detail(userId, false, refund.getRefundNo());
    }

    @Override
    public RefundView approve(String refundNo, String remark) {
        Refund refund = transactionTemplate.execute(status -> {
            Refund locked = refundMapper.findByRefundNoForUpdate(refundNo);
            if (locked == null) {
                throw BusinessException.notFound("退款单不存在");
            }
            if (locked.getStatus() == null || locked.getStatus() != RefundStatus.PENDING_AUDIT) {
                throw BusinessException.conflict("REFUND_NOT_PENDING", "退款单当前不可审批");
            }
            if (refundMapper.markProcessingIfPending(refundNo, trimOrNull(remark)) != 1) {
                throw BusinessException.conflict("REFUND_STATUS_CHANGED", "退款单状态已变化，请刷新后重试");
            }
            return locked;
        });
        if (refund == null) {
            throw new IllegalStateException("审批事务未返回退款单");
        }

        Payment payment = paymentMapper.findByPaymentNo(refund.getPaymentNo());
        if (payment == null) {
            markFailed(refundNo, "支付单不存在");
            throw BusinessException.conflict("PAYMENT_NOT_FOUND", "支付单不存在，无法退款");
        }

        RefundResult result;
        try {
            result = gateway.refund(new RefundCommand(payment.getPaymentNo(), payment.getChannelTradeNo(),
                    refund.getRefundNo(), refund.getAmount(), refund.getReason()));
        } catch (RuntimeException ex) {
            // 网络超时等异常不代表渠道未退款：保持退款中并继续占用额度，等待主动查单
            log.error("渠道退款调用异常，退款单保持退款中: refundNo={}", refundNo, ex);
            return detailOf(refundNo);
        }

        if (result.isSuccess()) {
            final RefundResult succeeded = result;
            transactionTemplate.executeWithoutResult(status -> applyRefundSuccess(refundNo, succeeded));
            log.info("Refund succeeded: refundNo={}, orderId={}, amount={}",
                    refundNo, refund.getOrderId(), refund.getAmount());
        } else if (result.isUnknown()) {
            log.warn("退款结果未确认，保持退款中并等待查单: refundNo={}, reason={}",
                    refundNo, result.getFailureReason());
        } else {
            markFailed(refundNo, result.getFailureReason());
            log.warn("Refund rejected by channel: refundNo={}, reason={}", refundNo, result.getFailureReason());
        }
        return detailOf(refundNo);
    }

    @Override
    public RefundView sync(String refundNo) {
        Refund refund = refundMapper.findByRefundNo(refundNo);
        if (refund == null) {
            throw BusinessException.notFound("退款单不存在");
        }
        if (refund.getStatus() == null || refund.getStatus() != RefundStatus.PROCESSING) {
            throw BusinessException.conflict("REFUND_NOT_PROCESSING", "只有退款中的退款单可以同步渠道结果");
        }

        RefundQueryResult query;
        try {
            query = gateway.queryRefund(refund.getPaymentNo(), refundNo);
        } catch (RuntimeException ex) {
            log.warn("退款查询失败，保持退款中: refundNo={}", refundNo, ex);
            return detailOf(refundNo);
        }
        if (!query.isRequestSuccess() || !query.isRefundSuccess()) {
            return detailOf(refundNo);
        }
        if (amountMismatch(refund.getAmount(), query.getRefundAmount())) {
            log.error("退款查询金额不一致，保持退款中并人工核查: refundNo={}, expected={}, actual={}",
                    refundNo, refund.getAmount(), query.getRefundAmount());
            throw BusinessException.conflict("REFUND_AMOUNT_MISMATCH", "渠道退款金额与本地退款单不一致，请人工核查");
        }

        RefundResult result = RefundResult.success(query.getTradeNo());
        transactionTemplate.executeWithoutResult(status -> applyRefundSuccess(refundNo, result));
        return detailOf(refundNo);
    }

    @Override
    public RefundView reject(String refundNo, String remark) {
        transactionTemplate.executeWithoutResult(status -> {
            Refund locked = refundMapper.findByRefundNoForUpdate(refundNo);
            if (locked == null) {
                throw BusinessException.notFound("退款单不存在");
            }
            if (locked.getStatus() == null || locked.getStatus() != RefundStatus.PENDING_AUDIT) {
                throw BusinessException.conflict("REFUND_NOT_PENDING", "退款单当前不可审批");
            }
            if (refundMapper.markRejectedIfPending(refundNo, trimOrDefault(remark, "管理员拒绝退款")) != 1) {
                throw BusinessException.conflict("REFUND_STATUS_CHANGED", "退款单状态已变化，请刷新后重试");
            }
        });
        return detailOf(refundNo);
    }

    @Override
    public RefundView cancel(Long userId, String refundNo) {
        transactionTemplate.executeWithoutResult(status -> {
            Refund locked = refundMapper.findByRefundNoForUpdate(refundNo);
            if (locked == null || !locked.getUserId().equals(userId)) {
                throw BusinessException.notFound("退款单不存在或无权访问");
            }
            if (locked.getStatus() == null || locked.getStatus() != RefundStatus.PENDING_AUDIT) {
                throw BusinessException.conflict("REFUND_NOT_PENDING", "只有待审批的退款申请可以撤回");
            }
            if (refundMapper.markCancelledIfPending(refundNo) != 1) {
                throw BusinessException.conflict("REFUND_STATUS_CHANGED", "退款单状态已变化，请刷新后重试");
            }
        });
        return detailOf(refundNo);
    }

    @Override
    public List<RefundView> list(Long userId, boolean admin) {
        List<Refund> refunds = admin ? refundMapper.findAll() : refundMapper.findByUserId(userId);
        return refunds.stream().map(this::toView).collect(Collectors.toList());
    }

    @Override
    public RefundView detail(Long userId, boolean admin, String refundNo) {
        Refund refund = refundMapper.findByRefundNo(refundNo);
        if (refund == null || (!admin && !refund.getUserId().equals(userId))) {
            throw BusinessException.notFound("退款单不存在或无权访问");
        }
        return toView(refund);
    }

    private RefundView detailOf(String refundNo) {
        Refund refund = refundMapper.findByRefundNo(refundNo);
        if (refund == null) {
            throw BusinessException.notFound("退款单不存在");
        }
        return toView(refund);
    }

    private RefundView toView(Refund refund) {
        Order order = orderMapper.findById(refund.getOrderId());
        Payment payment = paymentMapper.findByPaymentNo(refund.getPaymentNo());
        BigDecimal success = money(refundMapper.sumSuccessAmountByPaymentId(refund.getPaymentId()));
        BigDecimal reserved = money(refundMapper.sumReservedAmountByPaymentId(refund.getPaymentId()));
        return RefundView.from(refund, order, payment, success, reserved);
    }

    /**
     * 退款成功落账。以退款单行锁和支付单行锁串行化累计金额判断，
     * 只有累计成功金额达到支付金额时才回补库存并把订单/支付单置为终态。
     */
    private void applyRefundSuccess(String refundNo, RefundResult result) {
        Refund snapshot = refundMapper.findByRefundNo(refundNo);
        if (snapshot == null) {
            throw new IllegalStateException("退款单不存在: " + refundNo);
        }
        // 统一加锁顺序：订单 -> 支付单 -> 退款单，避免与申请/订单状态变更死锁
        Order order = orderMapper.findByIdForUpdate(snapshot.getOrderId());
        Payment payment = paymentMapper.findByPaymentNoForUpdate(snapshot.getPaymentNo());
        Refund refund = refundMapper.findByRefundNoForUpdate(refundNo);
        if (refund == null || payment == null) {
            throw new IllegalStateException("退款单或支付单不存在: " + refundNo);
        }
        if (refund.getStatus() != null && refund.getStatus() == RefundStatus.SUCCESS) {
            return;
        }
        if (refund.getStatus() == null || refund.getStatus() != RefundStatus.PROCESSING) {
            throw BusinessException.conflict("REFUND_STATE_CONFLICT", "退款单当前状态不能落为成功");
        }
        if (refundMapper.markSuccessIfProcessing(refundNo, result.getChannelRefundNo(),
                payment.getChannelTradeNo()) != 1) {
            return;
        }

        BigDecimal successAmount = money(refundMapper.sumSuccessAmountByPaymentId(payment.getId()));
        boolean fullyRefunded = successAmount.compareTo(money(payment.getAmount())) >= 0;
        if (!fullyRefunded) {
            // 部分退款：订单与支付单保持原状态，不回补库存
            return;
        }

        if (paymentMapper.markRefundedIfSuccess(payment.getPaymentNo()) == 0
                && payment.getStatus() != null && payment.getStatus() != 4) {
            log.error("全额退款时支付单状态异常: paymentNo={}, status={}",
                    payment.getPaymentNo(), payment.getStatus());
        }

        if (order == null || order.getStatus() == null) {
            log.error("退款成功但订单不存在: refundNo={}, orderId={}", refundNo, refund.getOrderId());
            return;
        }
        int current = order.getStatus();
        if (current == OrderStatus.REFUNDED) {
            return;
        }
        if (OrderStatus.isRefundable(current)) {
            List<OrderItem> items = orderItemMapper.findByOrderId(order.getId());
            for (OrderItem item : items) {
                productMapper.increaseStock(item.getProductId(), item.getQuantity());
            }
            orderMapper.updateStatusIfCurrent(order.getId(), current, OrderStatus.REFUNDED);
        } else if (current == OrderStatus.CANCELLED) {
            // 取消订单的库存已在取消时回补，不能重复增加；仍将订单标记为已退款
            log.warn("全额退款时订单已取消，跳过库存重复回补: refundNo={}, orderId={}",
                    refundNo, order.getId());
            orderMapper.updateStatusIfCurrent(order.getId(), current, OrderStatus.REFUNDED);
        } else {
            log.error("全额退款时订单状态异常，未回补库存: refundNo={}, orderId={}, status={}",
                    refundNo, order.getId(), current);
        }
    }

    private void markFailed(String refundNo, String reason) {
        transactionTemplate.executeWithoutResult(status ->
                refundMapper.markFailedIfProcessing(refundNo, trimOrDefault(reason, "渠道退款失败")));
    }

    private boolean amountMismatch(BigDecimal expected, String actual) {
        if (actual == null || actual.trim().isEmpty()) {
            return true;
        }
        try {
            return new BigDecimal(actual.trim()).setScale(2, RoundingMode.UNNECESSARY)
                    .compareTo(money(expected)) != 0;
        } catch (NumberFormatException | ArithmeticException ex) {
            return true;
        }
    }

    private BigDecimal money(BigDecimal value) {
        return value == null ? BigDecimal.ZERO : value.setScale(2, RoundingMode.HALF_UP);
    }

    private String trimOrDefault(String value, String fallback) {
        String trimmed = trimOrNull(value);
        return trimmed == null ? fallback : trimmed;
    }

    private String trimOrNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    private String generateRefundNo() {
        return "REF" + System.currentTimeMillis()
                + UUID.randomUUID().toString().replace("-", "").substring(0, 8).toUpperCase();
    }
}
