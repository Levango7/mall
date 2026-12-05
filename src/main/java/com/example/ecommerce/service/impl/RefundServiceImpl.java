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
import com.example.ecommerce.payment.RefundResult;
import com.example.ecommerce.service.RefundService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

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
        Payment payment = paymentMapper.findSuccessByOrderId(order.getId());
        if (payment == null) {
            throw BusinessException.conflict("PAYMENT_NOT_REFUNDABLE", "订单没有可退款的支付记录");
        }
        if (refundMapper.findActiveByPaymentId(payment.getId()) != null) {
            throw BusinessException.conflict("REFUND_EXISTS", "该订单已有处理中的退款申请");
        }

        Refund refund = new Refund();
        refund.setRefundNo(generateRefundNo());
        refund.setPaymentId(payment.getId());
        refund.setPaymentNo(payment.getPaymentNo());
        refund.setOrderId(order.getId());
        refund.setUserId(userId);
        refund.setProvider(payment.getProvider());
        refund.setAmount(payment.getAmount());
        refund.setStatus(RefundStatus.PENDING_AUDIT);
        refund.setReason(trimOrDefault(request.getReason(), DEFAULT_REASON));
        refund.setChannelTradeNo(payment.getChannelTradeNo());
        try {
            refundMapper.insert(refund);
        } catch (DuplicateKeyException ex) {
            // 并发申请时由唯一索引兜底
            throw BusinessException.conflict("REFUND_EXISTS", "该订单已有处理中的退款申请");
        }
        log.info("Refund applied: refundNo={}, orderId={}, amount={}",
                refund.getRefundNo(), order.getId(), refund.getAmount());
        return RefundView.from(refund, order);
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
            log.error("渠道退款调用异常: refundNo={}", refundNo, ex);
            result = RefundResult.failure("渠道退款调用异常");
        }

        if (result.isSuccess()) {
            final RefundResult succeeded = result;
            transactionTemplate.executeWithoutResult(status -> applyRefundSuccess(refund, payment, succeeded));
            log.info("Refund succeeded: refundNo={}, orderId={}, channelRefundNo={}",
                    refundNo, refund.getOrderId(), succeeded.getChannelRefundNo());
        } else {
            markFailed(refundNo, result.getFailureReason());
            log.warn("Refund failed: refundNo={}, reason={}", refundNo, result.getFailureReason());
        }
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
        return refunds.stream()
                .map(refund -> RefundView.from(refund, orderMapper.findById(refund.getOrderId())))
                .collect(Collectors.toList());
    }

    @Override
    public RefundView detail(Long userId, boolean admin, String refundNo) {
        Refund refund = refundMapper.findByRefundNo(refundNo);
        if (refund == null || (!admin && !refund.getUserId().equals(userId))) {
            throw BusinessException.notFound("退款单不存在或无权访问");
        }
        return RefundView.from(refund, orderMapper.findById(refund.getOrderId()));
    }

    /** 退款成功落账：退款单置成功、支付单置已退款、订单置已退款并回补库存 */
    private void applyRefundSuccess(Refund refund, Payment payment, RefundResult result) {
        refundMapper.markSuccessIfProcessing(refund.getRefundNo(), result.getChannelRefundNo(),
                payment.getChannelTradeNo());
        paymentMapper.markRefundedIfSuccess(payment.getPaymentNo());

        Order order = orderMapper.findByIdForUpdate(refund.getOrderId());
        if (order == null || order.getStatus() == null) {
            log.error("退款成功但订单不存在: refundNo={}, orderId={}", refund.getRefundNo(), refund.getOrderId());
            return;
        }
        int current = order.getStatus();
        if (OrderStatus.isRefundable(current)) {
            List<OrderItem> items = orderItemMapper.findByOrderId(order.getId());
            for (OrderItem item : items) {
                productMapper.increaseStock(item.getProductId(), item.getQuantity());
            }
        } else if (current == OrderStatus.CANCELLED) {
            // 取消订单的库存已在取消时回补，此处不再重复回补
            log.warn("退款成功但订单已取消，跳过库存回补: refundNo={}, orderId={}",
                    refund.getRefundNo(), order.getId());
        } else {
            log.error("退款成功但订单状态异常: refundNo={}, orderId={}, status={}",
                    refund.getRefundNo(), order.getId(), current);
            return;
        }
        orderMapper.updateStatusIfCurrent(order.getId(), current, OrderStatus.REFUNDED);
    }

    private void markFailed(String refundNo, String reason) {
        transactionTemplate.executeWithoutResult(status ->
                refundMapper.markFailedIfProcessing(refundNo, trimOrDefault(reason, "渠道退款失败")));
    }

    private RefundView detailOf(String refundNo) {
        Refund refund = refundMapper.findByRefundNo(refundNo);
        if (refund == null) {
            throw BusinessException.notFound("退款单不存在");
        }
        return RefundView.from(refund, orderMapper.findById(refund.getOrderId()));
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
