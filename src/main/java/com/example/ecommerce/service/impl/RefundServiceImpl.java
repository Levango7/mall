package com.example.ecommerce.service.impl;

import com.example.ecommerce.cache.ProductCatalogCache;
import com.example.ecommerce.common.BusinessException;
import com.example.ecommerce.common.MoneyAllocator;
import com.example.ecommerce.dto.OrderItemView;
import com.example.ecommerce.dto.OrderStatus;
import com.example.ecommerce.dto.RefundApplyRequest;
import com.example.ecommerce.dto.RefundAuditAction;
import com.example.ecommerce.dto.RefundAuditLogView;
import com.example.ecommerce.dto.RefundItemRequest;
import com.example.ecommerce.dto.RefundItemView;
import com.example.ecommerce.dto.RefundQuoteView;
import com.example.ecommerce.dto.RefundReturnShipRequest;
import com.example.ecommerce.dto.RefundStatus;
import com.example.ecommerce.dto.RefundableOrderView;
import com.example.ecommerce.dto.RefundView;
import com.example.ecommerce.entity.Order;
import com.example.ecommerce.entity.OrderItem;
import com.example.ecommerce.entity.Payment;
import com.example.ecommerce.entity.Refund;
import com.example.ecommerce.entity.RefundAuditLog;
import com.example.ecommerce.entity.RefundItem;
import com.example.ecommerce.entity.User;
import com.example.ecommerce.mapper.OrderItemMapper;
import com.example.ecommerce.mapper.RefundAuditLogMapper;
import com.example.ecommerce.mapper.RefundItemMapper;
import com.example.ecommerce.mapper.OrderMapper;
import com.example.ecommerce.mapper.PaymentMapper;
import com.example.ecommerce.mapper.ProductMapper;
import com.example.ecommerce.mapper.ProductSkuMapper;
import com.example.ecommerce.mapper.RefundMapper;
import com.example.ecommerce.mapper.UserMapper;
import com.example.ecommerce.service.CouponService;
import com.example.ecommerce.payment.ChannelNotification;
import com.example.ecommerce.payment.PaymentGateway;
import com.example.ecommerce.payment.PaymentGatewayRegistry;
import com.example.ecommerce.payment.RefundCommand;
import com.example.ecommerce.payment.RefundQueryResult;
import com.example.ecommerce.payment.RefundResult;
import com.example.ecommerce.service.RefundService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
public class RefundServiceImpl implements RefundService {
    private static final Logger log = LoggerFactory.getLogger(RefundServiceImpl.class);
    private static final String DEFAULT_REASON = "买家申请退款";
    private static final int MODE_AMOUNT = 1;
    private static final int MODE_ITEMIZED = 2;
    private static final int TYPE_ONLY_REFUND = 1;
    private static final int TYPE_RETURN_REFUND = 2;

    private final RefundMapper refundMapper;
    private final RefundItemMapper refundItemMapper;
    private final RefundAuditLogMapper refundAuditLogMapper;
    private final PaymentMapper paymentMapper;
    private final OrderMapper orderMapper;
    private final OrderItemMapper orderItemMapper;
    private final UserMapper userMapper;
    private final ProductMapper productMapper;
    private final ProductSkuMapper productSkuMapper;
    private final CouponService couponService;
    private final ProductCatalogCache productCatalogCache;
    private final PaymentGatewayRegistry gatewayRegistry;
    private final TransactionTemplate transactionTemplate;
    private final int completedRefundDays;
    private final String returnRecipientName;
    private final String returnPhone;
    private final String returnAddress;

    public RefundServiceImpl(RefundMapper refundMapper, RefundItemMapper refundItemMapper,
                             RefundAuditLogMapper refundAuditLogMapper,
                             PaymentMapper paymentMapper,
                             OrderMapper orderMapper, OrderItemMapper orderItemMapper,
                             UserMapper userMapper,
                             ProductMapper productMapper, ProductSkuMapper productSkuMapper,
                             CouponService couponService,
                             ProductCatalogCache productCatalogCache,
                             PaymentGatewayRegistry gatewayRegistry,
                             PlatformTransactionManager transactionManager,
                             @Value("${app.after-sale.completed-days:7}") int completedRefundDays,
                             @Value("${app.after-sale.return-recipient:演示退货收件人}") String returnRecipientName,
                             @Value("${app.after-sale.return-phone:13800000000}") String returnPhone,
                             @Value("${app.after-sale.return-address:上海市演示区退货路 1 号（仅本地演示）}") String returnAddress) {
        this.refundMapper = refundMapper;
        this.refundItemMapper = refundItemMapper;
        this.refundAuditLogMapper = refundAuditLogMapper;
        this.paymentMapper = paymentMapper;
        this.orderMapper = orderMapper;
        this.orderItemMapper = orderItemMapper;
        this.userMapper = userMapper;
        this.productMapper = productMapper;
        this.productSkuMapper = productSkuMapper;
        this.couponService = couponService;
        this.productCatalogCache = productCatalogCache;
        this.gatewayRegistry = gatewayRegistry;
        this.transactionTemplate = new TransactionTemplate(transactionManager);
        this.completedRefundDays = Math.max(completedRefundDays, 0);
        this.returnRecipientName = returnRecipientName;
        this.returnPhone = returnPhone;
        this.returnAddress = returnAddress;
    }

    @Override
    public RefundView apply(Long userId, RefundApplyRequest request) {
        if (request == null || request.getOrderId() == null) {
            throw BusinessException.badRequest("订单 ID 不能为空");
        }
        Order order = orderMapper.findByUserIdAndId(userId, request.getOrderId());
        if (order == null) {
            throw BusinessException.notFound("订单不存在或无权访问");
        }
        validateOrderEligibility(order);

        boolean itemized = request.getItems() != null;
        if (itemized && request.getItems().isEmpty()) {
            throw BusinessException.badRequest("明细退款至少选择一个商品");
        }
        int requestedMode = itemized ? MODE_ITEMIZED : MODE_AMOUNT;

        Refund refund = transactionTemplate.execute(status -> {
            // 统一加锁顺序：订单 -> 支付单 -> 订单明细 -> 退款单
            Order lockedOrder = orderMapper.findByIdForUpdate(order.getId());
            validateOrderEligibility(lockedOrder);
            if (lockedOrder.getRefundMode() != null && lockedOrder.getRefundMode() != requestedMode) {
                throw BusinessException.conflict("REFUND_MODE_CONFLICT",
                        "该订单已使用" + (lockedOrder.getRefundMode() == MODE_AMOUNT
                                ? "金额退款模式，不能再按商品明细申请" : "明细退款模式，不能再使用金额模式"));
            }

            Payment payment = paymentMapper.findSuccessByOrderIdForUpdate(order.getId());
            if (payment == null) {
                throw BusinessException.conflict("PAYMENT_NOT_REFUNDABLE", "订单没有可退款的支付记录");
            }
            if (refundMapper.findInflightByPaymentId(payment.getId()) != null) {
                throw BusinessException.conflict("REFUND_IN_PROGRESS", "该订单已有待审批、退款中或退货中的售后单");
            }
            BigDecimal reserved = money(refundMapper.sumReservedAmountByPaymentId(payment.getId()));
            BigDecimal remaining = money(payment.getAmount()).subtract(reserved).max(BigDecimal.ZERO);

            int refundType = normalizeRefundType(request.getRefundType(), lockedOrder.getStatus());
            BigDecimal requestedAmount;
            List<CalculatedItem> calculatedItems = Collections.emptyList();
            if (itemized) {
                calculatedItems = calculateItemsForUpdate(lockedOrder, request.getItems());
                requestedAmount = calculatedItems.stream().map(CalculatedItem::getRefundAmount)
                        .reduce(BigDecimal.ZERO, BigDecimal::add).setScale(2, RoundingMode.HALF_UP);
                if (request.getAmount() != null
                        && money(request.getAmount()).compareTo(requestedAmount) != 0) {
                    throw BusinessException.conflict("REFUND_AMOUNT_MISMATCH",
                            "客户端金额与服务端试算结果不一致，请刷新后重试");
                }
            } else {
                if (refundType != TYPE_ONLY_REFUND) {
                    throw BusinessException.badRequest("金额兼容模式仅支持仅退款，退货退款请选择商品明细");
                }
                if (request.getAmount() == null) {
                    throw BusinessException.badRequest("退款金额不能为空");
                }
                try {
                    requestedAmount = request.getAmount().setScale(2, RoundingMode.UNNECESSARY);
                } catch (ArithmeticException ex) {
                    throw BusinessException.badRequest("退款金额最多两位小数");
                }
                if (requestedAmount.compareTo(BigDecimal.ZERO) <= 0) {
                    throw BusinessException.badRequest("退款金额必须大于 0");
                }
            }
            if (requestedAmount.compareTo(remaining) > 0) {
                throw BusinessException.conflict("REFUND_AMOUNT_EXCEEDED",
                        "退款金额超过剩余可退金额 " + remaining.toPlainString());
            }
            if (requestedAmount.compareTo(BigDecimal.ZERO) <= 0) {
                throw BusinessException.conflict("REFUND_AMOUNT_EXCEEDED", "所选商品可退金额为 0");
            }

            Refund created = new Refund();
            created.setRefundNo(generateRefundNo());
            created.setPaymentId(payment.getId());
            created.setPaymentNo(payment.getPaymentNo());
            created.setOrderId(order.getId());
            created.setUserId(userId);
            created.setProvider(payment.getProvider());
            created.setAmount(requestedAmount);
            created.setStatus(RefundStatus.PENDING_AUDIT);
            created.setRefundType(refundType);
            created.setItemized(itemized);
            created.setReason(trimOrDefault(request.getReason(), DEFAULT_REASON));
            created.setChannelTradeNo(payment.getChannelTradeNo());
            try {
                refundMapper.insert(created);
                if (itemized) {
                    for (CalculatedItem item : calculatedItems) {
                        RefundItem refundItem = new RefundItem();
                        refundItem.setRefundId(created.getId());
                        refundItem.setOrderItemId(item.getOrderItem().getId());
                        refundItem.setQuantity(item.getQuantity());
                        refundItem.setGrossAmount(item.getGrossAmount());
                        refundItem.setDiscountAmount(item.getDiscountAmount());
                        refundItem.setRefundAmount(item.getRefundAmount());
                        refundItemMapper.insert(refundItem);
                    }
                }
                if (refundMapper.updateRefundModeIfAbsent(order.getId(), requestedMode) != 1
                        && lockedOrder.getRefundMode() == null) {
                    throw BusinessException.conflict("REFUND_MODE_CONFLICT", "订单退款模式已变化，请刷新后重试");
                }
                recordAudit(created, RefundAuditAction.APPLY, null, RefundStatus.PENDING_AUDIT,
                        0, userId, created.getReason());
            } catch (DuplicateKeyException ex) {
                throw BusinessException.conflict("REFUND_IN_PROGRESS", "该订单已有待审批、退款中或退货中的售后单");
            }
            return created;
        });
        if (refund == null) {
            throw new IllegalStateException("退款申请事务未返回结果");
        }
        log.info("Refund applied: refundNo={}, orderId={}, amount={}, itemized={}, type={}",
                refund.getRefundNo(), order.getId(), refund.getAmount(), itemized, refund.getRefundType());
        return detail(userId, false, refund.getRefundNo());
    }

    @Override
    public RefundableOrderView refundable(Long userId, Long orderId) {
        Order order = orderMapper.findByUserIdAndId(userId, orderId);
        if (order == null) {
            throw BusinessException.notFound("订单不存在或无权访问");
        }
        RefundableOrderView view = new RefundableOrderView();
        view.setOrderId(order.getId());
        view.setOrderNo(order.getOrderNo());
        view.setStatus(order.getStatus());
        view.setStatusText(OrderStatus.textOf(order.getStatus()));
        view.setRefundMode(order.getRefundMode());
        view.setAmountMode(order.getRefundMode() != null && order.getRefundMode() == MODE_AMOUNT);
        view.setAllowsOnlyRefund(OrderStatus.isRefundable(order.getStatus()));
        view.setAllowsReturnRefund(order.getStatus() != null
                && (order.getStatus() == OrderStatus.SHIPPED || order.getStatus() == OrderStatus.COMPLETED));
        view.setDeadline(completedDeadline(order));

        String blockedReason = eligibilityBlockReason(order);
        view.setRefundable(blockedReason == null);
        view.setReason(blockedReason);

        Payment payment = paymentMapper.findSuccessByOrderId(order.getId());
        if (payment != null) {
            BigDecimal reserved = money(refundMapper.sumReservedAmountByPaymentId(payment.getId()));
            view.setRemainingAmount(money(payment.getAmount()).subtract(reserved).max(BigDecimal.ZERO));
            Refund inflight = refundMapper.findInflightByPaymentId(payment.getId());
            view.setHasInflight(inflight != null);
            if (inflight != null && blockedReason == null) {
                view.setRefundable(false);
                view.setReason("该订单已有进行中的售后单");
            }
            if (view.getRemainingAmount() != null
                    && view.getRemainingAmount().compareTo(BigDecimal.ZERO) <= 0 && blockedReason == null) {
                view.setRefundable(false);
                view.setReason("订单已无可退金额");
            }
        } else if (blockedReason == null) {
            view.setRefundable(false);
            view.setReason("订单没有可退款的支付记录");
        }

        Map<Long, Integer> inflightByItem = inflightQuantities(order.getId());
        Map<Long, BigDecimal> inflightAmountByItem = inflightAmounts(order.getId());
        List<OrderItemView> itemViews = new ArrayList<>();
        for (OrderItem item : orderItemMapper.findByOrderId(order.getId())) {
            OrderItemView itemView = OrderItemView.from(item);
            int occupied = inflightByItem.getOrDefault(item.getId(), 0);
            BigDecimal occupiedAmount = inflightAmountByItem.getOrDefault(item.getId(), BigDecimal.ZERO);
            itemView.setInflightQuantity(occupied);
            int available = Math.max(itemView.getRefundableQuantity() - occupied, 0);
            itemView.setRefundableQuantity(available);
            itemView.setRefundableAmount(money(itemView.getRefundableAmount()
                    .subtract(occupiedAmount)).max(BigDecimal.ZERO));
            itemViews.add(itemView);
        }
        view.setItems(itemViews);
        return view;
    }

    @Override
    public RefundQuoteView quote(Long userId, RefundApplyRequest request) {
        if (request == null || request.getOrderId() == null) {
            throw BusinessException.badRequest("订单 ID 不能为空");
        }
        Order order = orderMapper.findByUserIdAndId(userId, request.getOrderId());
        if (order == null) {
            throw BusinessException.notFound("订单不存在或无权访问");
        }
        validateOrderEligibility(order);
        if (order.getRefundMode() != null && order.getRefundMode() != MODE_ITEMIZED) {
            throw BusinessException.conflict("REFUND_MODE_CONFLICT", "金额退款模式不支持明细试算");
        }
        if (request.getItems() == null || request.getItems().isEmpty()) {
            throw BusinessException.badRequest("请至少选择一个订单商品");
        }
        int refundType = normalizeRefundType(request.getRefundType(), order.getStatus());
        List<CalculatedItem> calculated = calculateItems(order, request.getItems(), false);

        RefundQuoteView view = new RefundQuoteView();
        view.setOrderId(order.getId());
        view.setRefundType(refundType);
        BigDecimal total = BigDecimal.ZERO;
        for (CalculatedItem source : calculated) {
            RefundQuoteView.Item item = new RefundQuoteView.Item();
            item.setOrderItemId(source.getOrderItem().getId());
            item.setProductName(source.getOrderItem().getProductName());
            item.setSkuSpec(source.getOrderItem().getSkuSpec());
            item.setQuantity(source.getQuantity());
            item.setRefundableQuantity(source.getRemainingQuantity());
            item.setGrossAmount(source.getGrossAmount());
            item.setDiscountAmount(source.getDiscountAmount());
            item.setRefundAmount(source.getRefundAmount());
            view.getItems().add(item);
            total = total.add(source.getRefundAmount());
        }
        view.setTotalAmount(total.setScale(2, RoundingMode.HALF_UP));
        return view;
    }

    @Override
    public RefundView returnShip(Long userId, String refundNo, RefundReturnShipRequest request) {
        String company = request.getShippingCompany() == null ? "" : request.getShippingCompany().trim();
        String shippingNo = request.getShippingNo() == null ? "" : request.getShippingNo().trim();
        if (company.isEmpty() || shippingNo.isEmpty()) {
            throw BusinessException.badRequest("物流公司和运单号不能为空");
        }
        transactionTemplate.executeWithoutResult(status -> {
            Refund refund = refundMapper.findByRefundNoForUpdate(refundNo);
            if (refund == null || !refund.getUserId().equals(userId)) {
                throw BusinessException.notFound("退款单不存在或无权访问");
            }
            if (refund.getStatus() == null || refund.getStatus() != RefundStatus.WAITING_RETURN) {
                throw BusinessException.conflict("REFUND_NOT_WAITING_RETURN", "只有待退货的售后单可以填写退货物流");
            }
            if (refundMapper.markReturnShippedIfWaiting(refundNo, company, shippingNo) != 1) {
                throw BusinessException.conflict("REFUND_STATUS_CHANGED", "售后状态已变化，请刷新后重试");
            }
            recordAudit(refund, RefundAuditAction.RETURN_SHIP, RefundStatus.WAITING_RETURN,
                    RefundStatus.WAITING_RECEIPT, 0, userId, company + " " + shippingNo);
        });
        return detailOf(refundNo);
    }

    @Override
    public RefundView confirmReturnReceipt(String refundNo, Long operatorId, String remark) {
        transactionTemplate.executeWithoutResult(status -> {
            Refund refund = refundMapper.findByRefundNoForUpdate(refundNo);
            if (refund == null) {
                throw BusinessException.notFound("退款单不存在");
            }
            if (refund.getStatus() == null || refund.getStatus() != RefundStatus.WAITING_RECEIPT) {
                throw BusinessException.conflict("REFUND_NOT_WAITING_RECEIPT", "只有待商家收货的售后单可以确认收货");
            }
            if (refundMapper.markReturnReceivedIfWaiting(refundNo) != 1) {
                throw BusinessException.conflict("REFUND_STATUS_CHANGED", "售后状态已变化，请刷新后重试");
            }
            recordAudit(refund, RefundAuditAction.CONFIRM_RECEIPT, RefundStatus.WAITING_RECEIPT,
                    RefundStatus.PROCESSING, 1, operatorId, remark);
        });
        log.info("Return received, start channel refund: refundNo={}, remark={}", refundNo, remark);
        return dispatchChannelRefund(refundNo);
    }

    @Override
    public RefundView approve(String refundNo, Long operatorId, String remark) {
        Refund refund = transactionTemplate.execute(status -> {
            Refund locked = refundMapper.findByRefundNoForUpdate(refundNo);
            if (locked == null) {
                throw BusinessException.notFound("退款单不存在");
            }
            if (locked.getStatus() == null || locked.getStatus() != RefundStatus.PENDING_AUDIT) {
                throw BusinessException.conflict("REFUND_NOT_PENDING", "退款单当前不可审批");
            }
            if (locked.getRefundType() != null && locked.getRefundType() == TYPE_RETURN_REFUND) {
                if (refundMapper.markWaitingReturnIfPending(refundNo, trimOrNull(remark),
                        returnRecipientName, returnPhone, returnAddress) != 1) {
                    throw BusinessException.conflict("REFUND_STATUS_CHANGED", "退款单状态已变化，请刷新后重试");
                }
            } else if (refundMapper.markProcessingIfPending(refundNo, trimOrNull(remark)) != 1) {
                throw BusinessException.conflict("REFUND_STATUS_CHANGED", "退款单状态已变化，请刷新后重试");
            }
            recordAudit(locked, RefundAuditAction.APPROVE, RefundStatus.PENDING_AUDIT,
                    locked.getRefundType() != null && locked.getRefundType() == TYPE_RETURN_REFUND
                            ? RefundStatus.WAITING_RETURN : RefundStatus.PROCESSING,
                    1, operatorId, remark);
            return locked;
        });
        if (refund == null) {
            throw new IllegalStateException("审批事务未返回退款单");
        }
        if (refund.getRefundType() != null && refund.getRefundType() == TYPE_RETURN_REFUND) {
            log.info("Return refund approved, waiting buyer shipment: refundNo={}", refundNo);
            return detailOf(refundNo);
        }
        return dispatchChannelRefund(refundNo);
    }

    /** 调用支付渠道发起退款；调用成功仅表示受理，最终成功由结果查询/通知落账 */
    private RefundView dispatchChannelRefund(String refundNo) {
        Refund refund = refundMapper.findByRefundNo(refundNo);
        if (refund == null) {
            throw BusinessException.notFound("退款单不存在");
        }
        Payment payment = paymentMapper.findByPaymentNo(refund.getPaymentNo());
        if (payment == null) {
            markFailed(refundNo, "支付单不存在");
            throw BusinessException.conflict("PAYMENT_NOT_FOUND", "支付单不存在，无法退款");
        }

        RefundResult result;
        try {
            PaymentGateway gateway = gatewayRegistry.get(payment.getProvider());
            result = gateway.refund(new RefundCommand(payment.getPaymentNo(), payment.getChannelTradeNo(),
                    refund.getRefundNo(), refund.getAmount(), payment.getAmount(), refund.getReason()));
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
            PaymentGateway gateway = gatewayRegistry.get(refund.getProvider());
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
    public void handleRefundNotification(ChannelNotification event) {
        if (event == null || event.getType() != ChannelNotification.Type.REFUND
                || !"SUCCESS".equals(event.getTradeState())) {
            return;
        }
        Refund refund = refundMapper.findByRefundNo(event.getRefundNo());
        if (refund == null || !refund.getPaymentNo().equals(event.getPaymentNo())) {
            throw BusinessException.notFound("退款单不存在或与支付单不匹配");
        }
        if (event.getRefundAmount() == null
                || amountMismatch(refund.getAmount(), event.getRefundAmount())) {
            throw BusinessException.conflict("REFUND_AMOUNT_MISMATCH", "渠道退款金额与本地退款单不一致");
        }
        if (refund.getStatus() != null && refund.getStatus() == RefundStatus.SUCCESS) {
            return;
        }
        if (refund.getStatus() == null || refund.getStatus() != RefundStatus.PROCESSING) {
            throw BusinessException.conflict("REFUND_STATE_CONFLICT", "退款单当前状态不能接收成功通知");
        }
        transactionTemplate.executeWithoutResult(status -> applyRefundSuccess(event.getRefundNo(),
                RefundResult.success(event.getChannelRefundNo())));
    }

    @Override
    public RefundView reject(String refundNo, Long operatorId, String remark) {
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
            recordAudit(locked, RefundAuditAction.REJECT, RefundStatus.PENDING_AUDIT,
                    RefundStatus.REJECTED, 1, operatorId, remark);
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
            recordAudit(locked, RefundAuditAction.WITHDRAW, RefundStatus.PENDING_AUDIT,
                    RefundStatus.CANCELLED, 0, userId, null);
        });
        return detailOf(refundNo);
    }

    @Override
    public RefundView requestPlatformIntervention(Long userId, String refundNo, String reason) {
        String value = reason == null ? "" : reason.trim();
        if (value.isEmpty()) {
            throw BusinessException.badRequest("请填写申请平台介入的原因");
        }
        if (value.length() > 200) {
            throw BusinessException.badRequest("原因不能超过 200 个字符");
        }
        transactionTemplate.executeWithoutResult(status -> {
            Refund locked = refundMapper.findByRefundNoForUpdate(refundNo);
            if (locked == null || !locked.getUserId().equals(userId)) {
                throw BusinessException.notFound("退款单不存在或无权访问");
            }
            int current = locked.getStatus() == null ? -1 : locked.getStatus();
            if (current != RefundStatus.PENDING_AUDIT && current != RefundStatus.REJECTED
                    && current != RefundStatus.WAITING_RETURN && current != RefundStatus.WAITING_RECEIPT) {
                throw BusinessException.conflict("PLATFORM_NOT_ALLOWED",
                        "当前售后状态不可申请平台介入");
            }
            if (Boolean.TRUE.equals(locked.getPlatformIntervened())) {
                throw BusinessException.conflict("PLATFORM_INTERVENED",
                        "已申请平台介入，请等待平台处理");
            }
            if (refundMapper.markPlatformIntervened(refundNo, value) != 1) {
                throw BusinessException.conflict("REFUND_STATUS_CHANGED",
                        "退款单状态已变化，请刷新后重试");
            }
        });
        return detailOf(refundNo);
    }

    @Override
    public List<RefundView> list(Long userId, boolean admin) {
        List<Refund> refunds = admin ? refundMapper.findAll() : refundMapper.findByUserId(userId);
        return toViews(refunds, admin);
    }

    @Override
    public RefundView detail(Long userId, boolean admin, String refundNo) {
        Refund refund = refundMapper.findByRefundNo(refundNo);
        if (refund == null || (!admin && !refund.getUserId().equals(userId))) {
            throw BusinessException.notFound("退款单不存在或无权访问");
        }
        return toView(refund, admin);
    }

    @Override
    public List<RefundAuditLogView> auditLogs(Long userId, boolean admin, String refundNo) {
        Refund refund = refundMapper.findByRefundNo(refundNo);
        if (refund == null || (!admin && !refund.getUserId().equals(userId))) {
            throw BusinessException.notFound("退款单不存在或无权访问");
        }
        return refundAuditLogMapper.findByRefundId(refund.getId()).stream()
                .map(RefundAuditLogView::from)
                .collect(Collectors.toList());
    }

    private RefundView detailOf(String refundNo) {
        Refund refund = refundMapper.findByRefundNo(refundNo);
        if (refund == null) {
            throw BusinessException.notFound("退款单不存在");
        }
        return toView(refund);
    }

    private RefundView toView(Refund refund) {
        return toView(refund, false);
    }

    /** 批量组装售后列表：订单、支付单、已退/占用金额、明细与买家信息各一次查询，避免 N+1 */
    private List<RefundView> toViews(List<Refund> refunds, boolean includeBuyer) {
        if (refunds == null || refunds.isEmpty()) {
            return Collections.emptyList();
        }
        Set<Long> orderIds = refunds.stream().map(Refund::getOrderId)
                .filter(Objects::nonNull).collect(Collectors.toSet());
        Set<String> paymentNos = refunds.stream().map(Refund::getPaymentNo)
                .filter(Objects::nonNull).collect(Collectors.toSet());
        Set<Long> paymentIds = refunds.stream().map(Refund::getPaymentId)
                .filter(Objects::nonNull).collect(Collectors.toSet());
        Set<Long> refundIds = refunds.stream().map(Refund::getId)
                .filter(Objects::nonNull).collect(Collectors.toSet());
        Set<Long> userIds = includeBuyer
                ? refunds.stream().map(Refund::getUserId).filter(Objects::nonNull).collect(Collectors.toSet())
                : Collections.emptySet();

        Map<Long, Order> orders = new HashMap<>();
        if (!orderIds.isEmpty()) {
            for (Order order : orderMapper.findByIds(orderIds)) {
                orders.put(order.getId(), order);
            }
        }
        Map<String, Payment> payments = new HashMap<>();
        if (!paymentNos.isEmpty()) {
            for (Payment payment : paymentMapper.findByPaymentNos(paymentNos)) {
                payments.put(payment.getPaymentNo(), payment);
            }
        }
        Map<Long, BigDecimal> successByPayment = new HashMap<>();
        Map<Long, BigDecimal> reservedByPayment = new HashMap<>();
        if (!paymentIds.isEmpty()) {
            for (Map<String, Object> row : refundMapper.sumSuccessAmountsByPaymentIds(paymentIds)) {
                putPaymentMoney(successByPayment, row, "amount");
            }
            for (Map<String, Object> row : refundMapper.sumReservedAmountsByPaymentIds(paymentIds)) {
                putPaymentMoney(reservedByPayment, row, "amount");
            }
        }
        Map<Long, List<RefundItem>> itemsByRefund = new HashMap<>();
        if (!refundIds.isEmpty()) {
            for (RefundItem item : refundItemMapper.findByRefundIds(refundIds)) {
                itemsByRefund.computeIfAbsent(item.getRefundId(), key -> new ArrayList<>()).add(item);
            }
        }
        Map<Long, User> users = new HashMap<>();
        if (includeBuyer && !userIds.isEmpty()) {
            for (User user : userMapper.findByIds(userIds)) {
                users.put(user.getId(), user);
            }
        }

        return refunds.stream().map(refund -> {
            Payment payment = payments.get(refund.getPaymentNo());
            BigDecimal success = money(successByPayment.get(refund.getPaymentId()));
            BigDecimal reserved = money(reservedByPayment.get(refund.getPaymentId()));
            RefundView view = RefundView.from(refund, orders.get(refund.getOrderId()),
                    payment, success, reserved);
            if (Boolean.TRUE.equals(refund.getItemized())) {
                view.setItems(itemsByRefund.getOrDefault(refund.getId(), Collections.emptyList())
                        .stream().map(RefundItemView::from).collect(Collectors.toList()));
            }
            if (includeBuyer) {
                User buyer = users.get(refund.getUserId());
                view.setBuyerUsername(buyer == null ? null : buyer.getUsername());
            }
            return view;
        }).collect(Collectors.toList());
    }

    private void putPaymentMoney(Map<Long, BigDecimal> target, Map<String, Object> row, String field) {
        Object idValue = row.get("paymentId");
        Object amountValue = row.get(field);
        if (idValue != null && amountValue != null) {
            target.put(((Number) idValue).longValue(), new BigDecimal(amountValue.toString()));
        }
    }

    private RefundView toView(Refund refund, boolean includeBuyer) {
        Order order = orderMapper.findById(refund.getOrderId());
        Payment payment = paymentMapper.findByPaymentNo(refund.getPaymentNo());
        BigDecimal success = money(refundMapper.sumSuccessAmountByPaymentId(refund.getPaymentId()));
        BigDecimal reserved = money(refundMapper.sumReservedAmountByPaymentId(refund.getPaymentId()));
        RefundView view = RefundView.from(refund, order, payment, success, reserved);
        if (Boolean.TRUE.equals(refund.getItemized())) {
            view.setItems(refundItemMapper.findByRefundId(refund.getId()).stream()
                    .map(RefundItemView::from).collect(Collectors.toList()));
        }
        if (includeBuyer) {
            User buyer = userMapper.findById(refund.getUserId());
            view.setBuyerUsername(buyer == null ? null : buyer.getUsername());
        }
        return view;
    }

    private Date completedDeadline(Order order) {
        if (order == null || order.getStatus() == null
                || order.getStatus() != OrderStatus.COMPLETED || order.getCompleteTime() == null) {
            return null;
        }
        return new Date(order.getCompleteTime().getTime()
                + completedRefundDays * 24L * 60L * 60L * 1000L);
    }

    private String eligibilityBlockReason(Order order) {
        if (order == null || !OrderStatus.isRefundable(order.getStatus())) {
            return "只有已支付、已发货或已完成订单可以申请退款";
        }
        Date deadline = completedDeadline(order);
        if (deadline != null && new Date().after(deadline)) {
            return "已超过确认收货后 " + completedRefundDays + " 天的售后申请期限";
        }
        return null;
    }

    private void validateOrderEligibility(Order order) {
        String reason = eligibilityBlockReason(order);
        if (reason != null) {
            String code = order != null && order.getStatus() != null
                    && order.getStatus() == OrderStatus.COMPLETED
                    ? "REFUND_WINDOW_CLOSED" : "ORDER_NOT_REFUNDABLE";
            throw BusinessException.conflict(code, reason);
        }
    }

    private int normalizeRefundType(Integer requestedType, int orderStatus) {
        int type = requestedType == null ? TYPE_ONLY_REFUND : requestedType;
        if (type != TYPE_ONLY_REFUND && type != TYPE_RETURN_REFUND) {
            throw BusinessException.badRequest("退款类型不合法");
        }
        if (type == TYPE_RETURN_REFUND && orderStatus != OrderStatus.SHIPPED
                && orderStatus != OrderStatus.COMPLETED) {
            throw BusinessException.conflict("RETURN_REFUND_NOT_ALLOWED", "已支付未发货订单只能申请仅退款");
        }
        return type;
    }

    private Map<Long, Integer> inflightQuantities(Long orderId) {
        Map<Long, Integer> result = new HashMap<>();
        for (Map<String, Object> row : refundItemMapper.sumInflightQuantitiesByOrderId(orderId)) {
            Object id = row.get("orderItemId");
            Object quantity = row.get("quantity");
            if (id != null) {
                result.put(((Number) id).longValue(),
                        quantity == null ? 0 : ((Number) quantity).intValue());
            }
        }
        return result;
    }

    private Map<Long, BigDecimal> inflightAmounts(Long orderId) {
        Map<Long, BigDecimal> result = new HashMap<>();
        for (Map<String, Object> row : refundItemMapper.sumInflightAmountsByOrderId(orderId)) {
            Object id = row.get("orderItemId");
            Object amount = row.get("amount");
            if (id != null) {
                result.put(((Number) id).longValue(), amount == null
                        ? BigDecimal.ZERO : new BigDecimal(amount.toString()));
            }
        }
        return result;
    }

    private List<CalculatedItem> calculateItemsForUpdate(Order order, List<RefundItemRequest> requests) {
        return calculateItems(order, requests, true);
    }

    /**
     * 计算本次明细退款。
     * 非最后一件按“剩余净金额 × 本次数量 / 剩余可退数量”四舍五入到分；
     * 若本次退完该明细全部剩余数量，则直接退还全部剩余净金额，吸收累计尾差。
     */
    private List<CalculatedItem> calculateItems(Order order, List<RefundItemRequest> requests,
                                                 boolean forUpdate) {
        if (requests == null || requests.isEmpty()) {
            throw BusinessException.badRequest("请至少选择一个订单商品");
        }
        Set<Long> seen = new HashSet<>();
        List<RefundItemRequest> ordered = new ArrayList<>(requests);
        ordered.sort(Comparator.comparing(RefundItemRequest::getOrderItemId,
                Comparator.nullsLast(Long::compareTo)));
        Map<Long, Integer> inflightByItem = inflightQuantities(order.getId());
        Map<Long, BigDecimal> inflightAmountByItem = inflightAmounts(order.getId());
        List<CalculatedItem> result = new ArrayList<>();

        for (RefundItemRequest request : ordered) {
            if (request == null || request.getOrderItemId() == null || request.getQuantity() == null) {
                throw BusinessException.badRequest("订单明细和退款数量不能为空");
            }
            if (request.getQuantity() <= 0) {
                throw BusinessException.badRequest("退款数量必须大于 0");
            }
            if (!seen.add(request.getOrderItemId())) {
                throw BusinessException.badRequest("同一订单明细不能重复提交");
            }
            OrderItem item = forUpdate
                    ? orderItemMapper.findByIdAndOrderIdForUpdate(request.getOrderItemId(), order.getId())
                    : orderItemMapper.findByOrderId(order.getId()).stream()
                            .filter(candidate -> request.getOrderItemId().equals(candidate.getId()))
                            .findFirst().orElse(null);
            if (item == null) {
                throw BusinessException.badRequest("订单明细不存在或不属于当前订单");
            }

            int purchased = item.getQuantity() == null ? 0 : item.getQuantity();
            int refunded = item.getRefundedQuantity() == null ? 0 : item.getRefundedQuantity();
            int inflight = inflightByItem.getOrDefault(item.getId(), 0);
            int remainingQuantity = purchased - refunded - inflight;
            if (request.getQuantity() > remainingQuantity) {
                throw BusinessException.conflict("REFUND_QUANTITY_EXCEEDED",
                        "商品“" + item.getProductName() + "”最多还可退 "
                                + Math.max(remainingQuantity, 0) + " 件");
            }

            long grossCents = MoneyAllocator.cents(item.getPrice()
                    .multiply(BigDecimal.valueOf(request.getQuantity())));
            BigDecimal originalNet = money(item.getPrice()
                    .multiply(BigDecimal.valueOf(purchased))
                    .subtract(item.getDiscountAmount() == null ? BigDecimal.ZERO : item.getDiscountAmount()));
            BigDecimal refundedAmount = money(item.getRefundedAmount());
            BigDecimal inflightAmount = inflightAmountByItem.getOrDefault(item.getId(), BigDecimal.ZERO);
            long remainingNetCents = MoneyAllocator.cents(originalNet.subtract(refundedAmount)
                    .subtract(inflightAmount).max(BigDecimal.ZERO));
            long refundCents;
            if (request.getQuantity() == remainingQuantity) {
                refundCents = remainingNetCents;
            } else {
                refundCents = BigDecimal.valueOf(remainingNetCents)
                        .multiply(BigDecimal.valueOf(request.getQuantity()))
                        .divide(BigDecimal.valueOf(remainingQuantity), 0, RoundingMode.HALF_UP)
                        .longValueExact();
            }
            if (refundCents > grossCents) {
                throw BusinessException.conflict("REFUND_AMOUNT_EXCEEDED", "明细退款金额超过商品原价，请核查优惠分摊");
            }
            long discountCents = grossCents - refundCents;

            CalculatedItem calculated = new CalculatedItem();
            calculated.setOrderItem(item);
            calculated.setQuantity(request.getQuantity());
            calculated.setRemainingQuantity(remainingQuantity);
            calculated.setGrossAmount(MoneyAllocator.yuan(grossCents));
            calculated.setDiscountAmount(MoneyAllocator.yuan(discountCents));
            calculated.setRefundAmount(MoneyAllocator.yuan(refundCents));
            result.add(calculated);
        }
        return result;
    }

    /** 一次明细申请的服务端计算结果 */
    private static final class CalculatedItem {
        private OrderItem orderItem;
        private int quantity;
        private int remainingQuantity;
        private BigDecimal grossAmount;
        private BigDecimal discountAmount;
        private BigDecimal refundAmount;

        private OrderItem getOrderItem() { return orderItem; }
        private void setOrderItem(OrderItem orderItem) { this.orderItem = orderItem; }
        private int getQuantity() { return quantity; }
        private void setQuantity(int quantity) { this.quantity = quantity; }
        private int getRemainingQuantity() { return remainingQuantity; }
        private void setRemainingQuantity(int remainingQuantity) { this.remainingQuantity = remainingQuantity; }
        private BigDecimal getGrossAmount() { return grossAmount; }
        private void setGrossAmount(BigDecimal grossAmount) { this.grossAmount = grossAmount; }
        private BigDecimal getDiscountAmount() { return discountAmount; }
        private void setDiscountAmount(BigDecimal discountAmount) { this.discountAmount = discountAmount; }
        private BigDecimal getRefundAmount() { return refundAmount; }
        private void setRefundAmount(BigDecimal refundAmount) { this.refundAmount = refundAmount; }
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
        recordAudit(refund, RefundAuditAction.CHANNEL_SUCCESS, RefundStatus.PROCESSING,
                RefundStatus.SUCCESS, 2, null, result.getChannelRefundNo());
        if (Boolean.TRUE.equals(refund.getItemized())) {
            applyItemizedRefundSuccess(order, payment, refund);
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
                if (item.getSkuId() != null) {
                    productSkuMapper.increaseStock(item.getSkuId(), item.getQuantity());
                } else {
                    productMapper.increaseStock(item.getProductId(), item.getQuantity());
                }
                productCatalogCache.evictProduct(item.getProductId());
            }
            orderMapper.updateStatusIfCurrent(order.getId(), current, OrderStatus.REFUNDED);
            // 全额退款完成后返还已核销的优惠券
            couponService.returnForRefund(order.getId());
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

    /**
     * 明细模式成功落账。调用本方法前订单、支付单、退款单已锁定，且退款单刚从 1 更新为 2。
     */
    private void applyItemizedRefundSuccess(Order order, Payment payment, Refund refund) {
        if (order == null) {
            log.error("明细退款成功但订单不存在: refundNo={}, orderId={}", refund.getRefundNo(), refund.getOrderId());
            return;
        }
        List<RefundItem> refundItems = refundItemMapper.findByRefundId(refund.getId());
        for (RefundItem refundItem : refundItems) {
            if (orderItemMapper.addRefundedAmounts(refundItem.getOrderItemId(),
                    refundItem.getQuantity(), refundItem.getRefundAmount()) != 1) {
                throw new IllegalStateException("订单明细累计退款更新失败，可能超过购买数量: "
                        + refundItem.getOrderItemId());
            }
        }

        boolean shouldRestoreStock = !Boolean.TRUE.equals(refund.getStockRestored())
                && (refund.getRefundType() == null || refund.getRefundType() == TYPE_ONLY_REFUND
                ? order.getStatus() == OrderStatus.PAID
                : refund.getRefundType() == TYPE_RETURN_REFUND
                && refund.getReturnReceiveTime() != null);
        if (shouldRestoreStock) {
            for (RefundItem refundItem : refundItems) {
                OrderItem orderItem = orderItemMapper.findByIdAndOrderIdForUpdate(
                        refundItem.getOrderItemId(), order.getId());
                if (orderItem == null) {
                    throw new IllegalStateException("退款明细对应的订单商品不存在: "
                            + refundItem.getOrderItemId());
                }
                if (orderItem.getSkuId() != null) {
                    productSkuMapper.increaseStock(orderItem.getSkuId(), refundItem.getQuantity());
                    productSkuMapper.increaseProductStockBySkuStock(orderItem.getProductId());
                } else {
                    productMapper.increaseStock(orderItem.getProductId(), refundItem.getQuantity());
                }
                productCatalogCache.evictProduct(orderItem.getProductId());
            }
            if (refundMapper.markStockRestoredIfNot(refund.getId()) != 1) {
                throw new IllegalStateException("退款单库存回补标记更新失败: " + refund.getRefundNo());
            }
        }

        List<OrderItem> allItems = orderItemMapper.findByOrderId(order.getId());
        boolean allQuantitiesRefunded = !allItems.isEmpty();
        BigDecimal refundedNet = BigDecimal.ZERO;
        for (OrderItem item : allItems) {
            int quantity = item.getQuantity() == null ? 0 : item.getQuantity();
            int refundedQuantity = item.getRefundedQuantity() == null ? 0 : item.getRefundedQuantity();
            if (refundedQuantity < quantity) {
                allQuantitiesRefunded = false;
            }
            refundedNet = refundedNet.add(item.getRefundedAmount() == null
                    ? BigDecimal.ZERO : item.getRefundedAmount());
        }
        BigDecimal orderNet = money(order.getGoodsAmount()).subtract(money(order.getDiscountAmount()));
        boolean fullAmountReached = money(refundMapper.sumSuccessAmountByPaymentId(payment.getId()))
                .compareTo(money(payment.getAmount())) >= 0;
        boolean fullyRefunded = allQuantitiesRefunded
                || refundedNet.setScale(2, RoundingMode.HALF_UP).compareTo(orderNet.max(BigDecimal.ZERO)) >= 0
                || fullAmountReached;
        if (!fullyRefunded) {
            return;
        }

        if (paymentMapper.markRefundedIfSuccess(payment.getPaymentNo()) == 0
                && payment.getStatus() != null && payment.getStatus() != 4) {
            log.error("明细全额退款时支付单状态异常: paymentNo={}, status={}",
                    payment.getPaymentNo(), payment.getStatus());
        }
        int current = order.getStatus();
        if (current == OrderStatus.REFUNDED) {
            return;
        }
        if (OrderStatus.isRefundable(current) || current == OrderStatus.CANCELLED) {
            orderMapper.updateStatusIfCurrent(order.getId(), current, OrderStatus.REFUNDED);
            couponService.returnForRefund(order.getId());
        } else {
            log.error("明细全额退款时订单状态异常: refundNo={}, orderId={}, status={}",
                    refund.getRefundNo(), order.getId(), current);
        }
    }

    private void markFailed(String refundNo, String reason) {
        transactionTemplate.executeWithoutResult(status -> {
            Refund refund = refundMapper.findByRefundNo(refundNo);
            if (refund == null) {
                return;
            }
            String remark = trimOrDefault(reason, "渠道退款失败");
            if (refundMapper.markFailedIfProcessing(refundNo, remark) == 1) {
                recordAudit(refund, RefundAuditAction.CHANNEL_FAIL, RefundStatus.PROCESSING,
                        RefundStatus.FAILED, 2, null, remark);
            }
        });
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

    /** 追加一条售后操作留痕，与状态变更处于同一事务 */
    private void recordAudit(Refund refund, String action, Integer fromStatus, Integer toStatus,
                             int operatorRole, Long operatorId, String remark) {
        RefundAuditLog entry = new RefundAuditLog();
        entry.setRefundId(refund.getId());
        entry.setOrderId(refund.getOrderId());
        entry.setAction(action);
        entry.setFromStatus(fromStatus);
        entry.setToStatus(toStatus);
        entry.setOperatorRole(operatorRole);
        entry.setOperatorId(operatorId);
        String trimmed = trimOrNull(remark);
        entry.setRemark(trimmed != null && trimmed.length() > 500
                ? trimmed.substring(0, 500) : trimmed);
        refundAuditLogMapper.insert(entry);
    }

    private String generateRefundNo() {
        return "REF" + System.currentTimeMillis()
                + UUID.randomUUID().toString().replace("-", "").substring(0, 8).toUpperCase();
    }
}
