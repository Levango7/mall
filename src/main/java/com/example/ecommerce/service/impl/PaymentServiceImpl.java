package com.example.ecommerce.service.impl;

import com.example.ecommerce.common.BusinessException;
import com.example.ecommerce.dto.OrderStatus;
import com.example.ecommerce.dto.PaymentCreateRequest;
import com.example.ecommerce.dto.PaymentNotifyResult;
import com.example.ecommerce.dto.PaymentStatus;
import com.example.ecommerce.dto.PaymentView;
import com.example.ecommerce.entity.Order;
import com.example.ecommerce.entity.Payment;
import com.example.ecommerce.entity.PaymentNotifyLog;
import com.example.ecommerce.mapper.OrderMapper;
import com.example.ecommerce.mapper.PaymentMapper;
import com.example.ecommerce.mapper.PaymentNotifyLogMapper;
import com.example.ecommerce.payment.ChannelNotification;
import com.example.ecommerce.payment.MockPaymentGateway;
import com.example.ecommerce.payment.NotificationParseException;
import com.example.ecommerce.payment.PaymentGateway;
import com.example.ecommerce.payment.PaymentGatewayProperties;
import com.example.ecommerce.payment.PaymentGatewayRegistry;
import com.example.ecommerce.payment.PaymentLaunchCommand;
import com.example.ecommerce.payment.PaymentLaunchResult;
import com.example.ecommerce.payment.PaymentNotification;
import com.example.ecommerce.payment.PaymentKeys;
import com.example.ecommerce.payment.PaymentQueryResult;
import com.example.ecommerce.payment.PaymentUrls;
import com.example.ecommerce.service.CouponService;
import com.example.ecommerce.service.PaymentService;
import com.example.ecommerce.service.RefundService;
import com.example.ecommerce.service.OrderTimeoutService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestClient;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Arrays;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;

@Service
public class PaymentServiceImpl implements PaymentService {
    private static final Logger log = LoggerFactory.getLogger(PaymentServiceImpl.class);
    private static final List<String> SUCCESS_TRADE_STATUSES =
            Arrays.asList("TRADE_SUCCESS", "TRADE_FINISHED");
    private static final String TRADE_CLOSED = "TRADE_CLOSED";

    private final PaymentMapper paymentMapper;
    private final PaymentNotifyLogMapper paymentNotifyLogMapper;
    private final OrderMapper orderMapper;
    private final PaymentGatewayRegistry gatewayRegistry;
    private final PaymentGatewayProperties properties;
    private final RefundService refundService;
    private final OrderTimeoutService orderTimeoutService;
    private final CouponService couponService;
    private final TransactionTemplate transactionTemplate;
    private final TransactionTemplate auditTemplate;
    private final RestClient restClient = RestClient.create();

    public PaymentServiceImpl(PaymentMapper paymentMapper, PaymentNotifyLogMapper paymentNotifyLogMapper,
                              OrderMapper orderMapper, PaymentGatewayRegistry gatewayRegistry,
                              PaymentGatewayProperties properties, RefundService refundService,
                              OrderTimeoutService orderTimeoutService, CouponService couponService,
                              PlatformTransactionManager transactionManager) {
        this.paymentMapper = paymentMapper;
        this.paymentNotifyLogMapper = paymentNotifyLogMapper;
        this.orderMapper = orderMapper;
        this.gatewayRegistry = gatewayRegistry;
        this.properties = properties;
        this.refundService = refundService;
        this.orderTimeoutService = orderTimeoutService;
        this.couponService = couponService;
        this.transactionTemplate = new TransactionTemplate(transactionManager);
        this.auditTemplate = new TransactionTemplate(transactionManager);
        this.auditTemplate.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public PaymentView create(Long userId, PaymentCreateRequest request, PaymentUrls urls) {
        Order order = orderMapper.findByUserIdAndId(userId, request.getOrderId());
        if (order == null) {
            throw BusinessException.notFound("订单不存在或无权访问");
        }
        // 串行化同一订单的支付单创建，并基于锁内最新状态判断是否仍可支付。
        Order lockedOrder = orderMapper.findByIdForUpdate(order.getId());
        if (lockedOrder != null) {
            order = lockedOrder;
        }
        // 已超过订单支付时限的订单不再创建新支付单；关单与释放库存由超时任务完成。
        if (order.getStatus() != null && order.getStatus() == OrderStatus.PENDING_PAYMENT
                && orderTimeoutService.isExpired(order)) {
            throw BusinessException.conflict("ORDER_EXPIRED", "订单已超过支付时限，请重新下单");
        }
        String explicitProvider = PaymentGatewayRegistry.normalize(request.getProvider());
        String requestedProvider = explicitProvider.isEmpty()
                ? gatewayRegistry.defaultProvider() : explicitProvider;
        Payment payment = paymentMapper.findByUserIdAndIdempotencyKey(userId, request.getIdempotencyKey());
        if (payment != null) {
            if (!order.getId().equals(payment.getOrderId())) {
                throw BusinessException.conflict("PAYMENT_IDEMPOTENCY_CONFLICT",
                        "相同幂等键不能用于不同订单");
            }
            // 只有客户端显式指定渠道时才校验渠道一致性；省略渠道的重试沿用原支付单，
            // 避免默认渠道变更后旧客户端幂等重试被误判为换渠道。
            if (!explicitProvider.isEmpty()
                    && !explicitProvider.equalsIgnoreCase(payment.getProvider())) {
                throw BusinessException.conflict("PAYMENT_IDEMPOTENCY_CONFLICT",
                        "相同幂等键不能用于不同支付渠道");
            }
            gatewayRegistry.get(payment.getProvider());
        } else {
            if (order.getStatus() == null || order.getStatus() != OrderStatus.PENDING_PAYMENT) {
                throw BusinessException.conflict("ORDER_NOT_PAYABLE", "只有待支付订单可以发起支付");
            }
            payment = paymentMapper.findReusableByOrderId(order.getId());
            if (payment != null && !requestedProvider.equalsIgnoreCase(payment.getProvider())) {
                throw BusinessException.conflict("PAYMENT_CHANNEL_MISMATCH",
                        "该订单已有待支付单，请继续使用原支付渠道完成支付");
            }
            // 显式指定未启用渠道时不得静默回退到其他渠道。
            gatewayRegistry.get(requestedProvider);
            if (payment == null) {
                Payment created = new Payment();
                created.setPaymentNo(generatePaymentNo());
                created.setOrderId(order.getId());
                created.setUserId(userId);
                created.setProvider(requestedProvider);
                created.setAmount(order.getTotalAmount());
                created.setStatus(PaymentStatus.CREATED);
                created.setIdempotencyKey(request.getIdempotencyKey());
                // 支付单不得晚于订单支付截止时间，避免订单已超时关闭后仍能完成支付
                Date expireTime = new Date(System.currentTimeMillis()
                        + properties.getExpireMinutes() * 60L * 1000L);
                Date orderDeadline = orderTimeoutService.deadlineOf(order);
                if (orderDeadline != null && orderDeadline.before(expireTime)) {
                    expireTime = orderDeadline;
                }
                created.setExpireTime(expireTime);
                paymentMapper.insert(created);
                payment = created;
                log.info("Payment created: paymentNo={}, orderId={}, provider={}, amount={}",
                        payment.getPaymentNo(), order.getId(), payment.getProvider(), payment.getAmount());
            }
        }
        return PaymentView.from(payment, order, urls.cashierUrl(payment.getPaymentNo()));
    }

    @Override
    public String cashierHtml(Long userId, String paymentNo, PaymentUrls urls, String csrfToken) {
        Payment payment = paymentMapper.findByPaymentNo(paymentNo);
        if (payment == null || !payment.getUserId().equals(userId)) {
            throw BusinessException.notFound("支付单不存在或无权访问");
        }
        if (payment.getStatus() == null || payment.getStatus() != PaymentStatus.CREATED) {
            throw BusinessException.conflict("PAYMENT_NOT_PENDING", "支付单当前不可支付");
        }
        if (payment.getExpireTime() != null
                && payment.getExpireTime().getTime() <= System.currentTimeMillis()) {
            paymentMapper.markClosedIfCreated(paymentNo);
            throw BusinessException.conflict("PAYMENT_EXPIRED", "支付单已过期，请重新发起支付");
        }
        Order order = orderMapper.findById(payment.getOrderId());
        if (order == null) {
            throw BusinessException.notFound("订单不存在");
        }
        // 收银台入口兜底：订单已超时则立即关单并释放库存，不再向渠道发起支付
        if (order.getStatus() != null && order.getStatus() == OrderStatus.PENDING_PAYMENT
                && orderTimeoutService.isExpired(order)) {
            if (orderTimeoutService.closeIfExpired(order.getId())) {
                throw BusinessException.conflict("ORDER_EXPIRED", "订单已超时关闭，请重新下单");
            }
            // 关单未成功说明订单/支付状态已并发变化，重新读取后再决定是否可以继续支付
            payment = paymentMapper.findByPaymentNo(paymentNo);
            if (payment == null || payment.getStatus() == null
                    || payment.getStatus() != PaymentStatus.CREATED) {
                throw BusinessException.conflict("PAYMENT_NOT_PENDING", "支付单当前不可支付");
            }
            order = orderMapper.findById(payment.getOrderId());
            if (order == null) {
                throw BusinessException.notFound("订单不存在");
            }
        }
        PaymentGateway gateway = gatewayRegistry.get(payment.getProvider());
        String channelReturnUrl = urls.channelReturnUrl(payment.getProvider(), payment.getPaymentNo());
        PaymentLaunchCommand command = new PaymentLaunchCommand(order.getId(), order.getOrderNo(),
                payment.getPaymentNo(), payment.getAmount(), "订单 " + order.getOrderNo(),
                urls.getNotifyUrl(), channelReturnUrl, urls.getContextPath(),
                properties.getExpireMinutes(), csrfToken, urls.getClientIp(),
                null, urls.getBaseUrl(), payment.getExpireTime());
        PaymentLaunchResult result = gateway.launch(command);
        if (result.getFormHtml() != null) {
            return result.getFormHtml();
        }
        if (result.getPayUrl() == null || !isHttpsUrl(result.getPayUrl())) {
            throw new IllegalStateException("支付渠道未返回有效的 H5 跳转地址");
        }
        // 不使用 meta refresh；由服务端 302 到渠道官方 HTTPS 地址，避免把渠道 URL 嵌入页面。
        return "REDIRECT:" + result.getPayUrl();
    }

    @Override
    public PaymentView detail(Long userId, boolean admin, String paymentNo) {
        Payment payment = requireVisible(userId, admin, paymentNo);
        return PaymentView.from(payment, orderMapper.findById(payment.getOrderId()), null);
    }

    @Override
    public PaymentView sync(Long userId, boolean admin, String paymentNo) {
        Payment payment = requireVisible(userId, admin, paymentNo);
        if (!PaymentStatus.isSuccess(payment.getStatus())) {
            applyQueryResult(payment, "source=sync");
            payment = paymentMapper.findByPaymentNo(paymentNo);
        }
        return PaymentView.from(payment, orderMapper.findById(payment.getOrderId()), null);
    }

    @Override
    public PaymentNotifyResult handleNotify(Map<String, String> params) {
        return handleNotification(PaymentNotification.form("ALIPAY", params));
    }

    @Override
    public PaymentNotifyResult handleNotification(PaymentNotification notification) {
        String provider = PaymentGatewayRegistry.normalize(notification.getProvider());
        PaymentGateway gateway;
        try {
            gateway = gatewayRegistry.get(provider);
        } catch (RuntimeException ex) {
            return PaymentNotifyResult.rejected("PROVIDER_DISABLED");
        }

        ChannelNotification event;
        try {
            event = gateway.parseNotification(notification);
        } catch (NotificationParseException ex) {
            String unverifiedPaymentNo = notification.getFormParams().get("out_trade_no");
            log.warn("支付通知验签/解密失败: provider={}, result={}", provider, ex.getResultCode());
            audit(unverifiedPaymentNo, null, null, null, false, ex.getResultCode(), "");
            return PaymentNotifyResult.rejected(ex.getResultCode());
        } catch (RuntimeException ex) {
            log.warn("支付通知解析异常: provider={}", provider, ex);
            audit(null, null, null, null, false, "NOTIFY_PARSE_ERROR", "");
            return PaymentNotifyResult.rejected("NOTIFY_PARSE_ERROR");
        }

        String auditSummary = "WECHAT".equals(provider) || "DOUYIN".equals(provider)
                ? "provider=" + provider + ";eventType=" + event.getType()
                : rawParams(notification.getFormParams());
        if (event.getType() == ChannelNotification.Type.IGNORED) {
            return PaymentNotifyResult.success();
        }
        if (!identityMatches(gateway, event)) {
            audit(event.getPaymentNo(), event.getChannelTradeNo(), event.getTradeState(),
                    event.getTotalAmount(), true, "APP_ID_MISMATCH", "");
            return PaymentNotifyResult.rejected("APP_ID_MISMATCH");
        }
        if (event.getType() == ChannelNotification.Type.REFUND) {
            return handleRefundEvent(provider, event, auditSummary);
        }

        String paymentNo = event.getPaymentNo();
        String tradeNo = event.getChannelTradeNo();
        String tradeStatus = event.getTradeState();
        String totalAmount = event.getTotalAmount();
        try {
            PaymentNotifyResult result = transactionTemplate.execute(status -> {
                lockOrderBeforePayment(paymentNo);
                Payment payment = paymentMapper.findByPaymentNoForUpdate(paymentNo);
                if (payment == null) {
                    audit(paymentNo, tradeNo, tradeStatus, totalAmount, true, "UNKNOWN_PAYMENT", auditSummary);
                    return PaymentNotifyResult.retryableFailure("UNKNOWN_PAYMENT");
                }
                if (!provider.equalsIgnoreCase(payment.getProvider())) {
                    audit(paymentNo, tradeNo, tradeStatus, totalAmount, true, "PROVIDER_MISMATCH", auditSummary);
                    return PaymentNotifyResult.rejected("PROVIDER_MISMATCH");
                }
                if (!isSuccessTradeStatus(tradeStatus)) {
                    if (isClosedTradeStatus(tradeStatus)) {
                        paymentMapper.markClosedIfCreated(paymentNo);
                    }
                    audit(paymentNo, tradeNo, tradeStatus, totalAmount, true, "NO_ACTION", auditSummary);
                    return PaymentNotifyResult.success();
                }
                return applyPaid(payment, tradeNo, tradeStatus, totalAmount, auditSummary);
            });
            if (result == null) {
                return PaymentNotifyResult.retryableFailure("PROCESS_ERROR");
            }
            if (result.isRetryable()) {
                return result;
            }
            return result;
        } catch (RuntimeException ex) {
            log.error("处理支付回调失败: paymentNo={}, provider={}", paymentNo, provider, ex);
            audit(paymentNo, tradeNo, tradeStatus, totalAmount, true, "PROCESS_ERROR", auditSummary);
            return PaymentNotifyResult.retryableFailure("PROCESS_ERROR");
        }
    }

    private PaymentNotifyResult handleRefundEvent(String provider, ChannelNotification event,
                                                   String auditSummary) {
        try {
            Payment payment = paymentMapper.findByPaymentNo(event.getPaymentNo());
            if (payment == null) {
                audit(event.getPaymentNo(), event.getChannelTradeNo(), event.getTradeState(),
                        null, true, "UNKNOWN_REFUND_PAYMENT", auditSummary);
                return PaymentNotifyResult.retryableFailure("UNKNOWN_PAYMENT");
            }
            if (!provider.equalsIgnoreCase(payment.getProvider())) {
                audit(event.getPaymentNo(), event.getChannelTradeNo(), event.getTradeState(),
                        event.getRefundAmount(), true, "PROVIDER_MISMATCH", auditSummary);
                return PaymentNotifyResult.rejected("PROVIDER_MISMATCH");
            }
            refundService.handleRefundNotification(event);
            audit(event.getPaymentNo(), event.getChannelTradeNo(), event.getTradeState(),
                    event.getRefundAmount(), true, "REFUND_NOTIFY_PROCESSED", auditSummary);
            return PaymentNotifyResult.success();
        } catch (RuntimeException ex) {
            log.warn("处理退款通知失败: paymentNo={}, refundNo={}",
                    event.getPaymentNo(), event.getRefundNo(), ex);
            audit(event.getPaymentNo(), event.getChannelTradeNo(), event.getTradeState(),
                    event.getRefundAmount(), true, "REFUND_PROCESS_ERROR", auditSummary);
            return PaymentNotifyResult.retryableFailure("REFUND_PROCESS_ERROR");
        }
    }

    @Override
    public String handleReturn(Map<String, String> params, PaymentUrls urls) {
        Map<String, String> safe = params == null ? Collections.emptyMap() : params;
        String paymentNo = safe.get("out_trade_no");
        if (paymentNo == null || paymentNo.trim().isEmpty()) {
            paymentNo = safe.get("paymentNo");
        }
        if (paymentNo == null || paymentNo.trim().isEmpty()) {
            return urls.getContextPath() + "/index.html";
        }
        Payment payment = paymentMapper.findByPaymentNo(paymentNo);
        if (payment == null) {
            return urls.paymentPageUrl(paymentNo);
        }
        PaymentGateway gateway = gatewayRegistry.get(payment.getProvider());
        String provider = PaymentGatewayRegistry.normalize(payment.getProvider());
        // 微信/抖音回跳没有可信签名，不能采信回跳参数，但可以按本地 paymentNo 主动查单兜底，
        // 避免异步通知延迟时结果页一直显示待支付。
        boolean unsignedChannel = "WECHAT".equals(provider) || "DOUYIN".equals(provider);
        boolean verified = gateway.verifyReturnSignature(safe);
        int status = payment.getStatus() == null ? -1 : payment.getStatus();
        boolean terminal = status == PaymentStatus.SUCCESS || status == PaymentStatus.REFUNDED;
        if (!terminal && (verified || unsignedChannel)) {
            try {
                applyQueryResult(payment, verified ? "source=return" : "source=return-query");
            } catch (RuntimeException ex) {
                log.warn("同步跳转查单失败: paymentNo={}", paymentNo, ex);
            }
        } else if (!terminal) {
            log.warn("同步跳转验签失败，仅跳转结果页: paymentNo={}", paymentNo);
        }
        return urls.paymentPageUrl(paymentNo);
    }

    @Override
    public void mockConfirm(Long userId, String paymentNo, PaymentUrls urls) {
        Payment payment = paymentMapper.findByPaymentNo(paymentNo);
        if (payment == null) {
            throw BusinessException.notFound("支付单不存在或无权访问");
        }
        PaymentGateway gateway = gatewayRegistry.get(payment.getProvider());
        if (!(gateway instanceof MockPaymentGateway)) {
            throw BusinessException.conflict("MOCK_PAYMENT_DISABLED", "当前支付渠道不支持模拟支付");
        }
        MockPaymentGateway mock = (MockPaymentGateway) gateway;
        if (payment == null || !payment.getUserId().equals(userId)) {
            throw BusinessException.notFound("支付单不存在或无权访问");
        }
        if (payment.getStatus() == null || payment.getStatus() != PaymentStatus.CREATED) {
            throw BusinessException.conflict("PAYMENT_NOT_PENDING", "支付单当前不可支付");
        }
        String amount = payment.getAmount().setScale(2, RoundingMode.HALF_UP).toPlainString();
        String tradeNo = "MOCK" + System.currentTimeMillis();
        mock.markPaid(paymentNo, tradeNo, amount);
        Map<String, String> notify = mock.buildSuccessNotify(paymentNo, tradeNo, amount);
        if ("inprocess".equalsIgnoreCase(properties.getMock().getNotifyMode())) {
            handleNotification(PaymentNotification.form("MOCK", notify));
            return;
        }
        MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
        notify.forEach(form::add);
        String mockNotifyUrl = urls.getBaseUrl() + "/api/payment/notify/mock";
        String reply = restClient.post()
                .uri(mockNotifyUrl)
                .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                .body(form)
                .retrieve()
                .body(String.class);
        if (!PaymentNotifyResult.SUCCESS.equals(reply)) {
            throw BusinessException.conflict("PAYMENT_NOTIFY_FAILED", "模拟支付回调处理失败");
        }
    }

    @Override
    public void closePendingByOrderId(Long orderId) {
        paymentMapper.closePendingByOrderId(orderId);
    }

    private void applyQueryResult(Payment payment, String source) {
        String paymentNo = payment.getPaymentNo();
        PaymentGateway gateway = gatewayRegistry.get(payment.getProvider());
        PaymentQueryResult query = gateway.query(paymentNo);
        if (query == null || !isSuccessTradeStatus(query.getTradeStatus())) {
            return;
        }
        if (query.getPaymentNo() != null && !paymentNo.equals(query.getPaymentNo())
                || query.getAppId() != null && !gateway.appId().equals(query.getAppId())
                || query.getMchId() != null && gateway.mchId() != null
                && !gateway.mchId().equals(query.getMchId())) {
            log.error("查单返回的商户单号或渠道身份不匹配，拒绝入账: paymentNo={}, provider={}",
                    paymentNo, payment.getProvider());
            return;
        }
        transactionTemplate.executeWithoutResult(status -> {
            lockOrderBeforePayment(paymentNo);
            Payment locked = paymentMapper.findByPaymentNoForUpdate(paymentNo);
            if (locked != null && !PaymentStatus.isSuccess(locked.getStatus())) {
                applyPaid(locked, query.getTradeNo(), query.getTradeStatus(), query.getTotalAmount(), source);
            }
        });
    }

    private boolean isHttpsUrl(String value) {
        try {
            java.net.URI uri = java.net.URI.create(value);
            return "https".equalsIgnoreCase(uri.getScheme()) && uri.getHost() != null;
        } catch (IllegalArgumentException ex) {
            return false;
        }
    }

    private boolean isSuccessTradeStatus(String status) {
        return "TRADE_SUCCESS".equals(status) || "TRADE_FINISHED".equals(status)
                || "SUCCESS".equals(status);
    }

    private boolean isClosedTradeStatus(String status) {
        return "TRADE_CLOSED".equals(status) || "CLOSED".equals(status);
    }

    /**
     * 校验通知归属：支付通知必须携带并匹配 appId；微信 V3 退款通知不返回 appId，
     * 因此退款事件仅在携带 appId 时校验。渠道配置了商户号时，mchId 必须匹配。
     */
    private boolean identityMatches(PaymentGateway gateway, ChannelNotification event) {
        if (event.getType() == ChannelNotification.Type.PAYMENT) {
            if (!gateway.appId().equals(event.getAppId())) {
                return false;
            }
        } else if (PaymentKeys.isNotBlank(event.getAppId())
                && !gateway.appId().equals(event.getAppId())) {
            return false;
        }
        return gateway.mchId() == null || gateway.mchId().equals(event.getMchId());
    }

    private PaymentNotifyResult applyPaid(Payment payment, String tradeNo, String tradeStatus,
                                          String totalAmount, String raw) {
        String paymentNo = payment.getPaymentNo();
        int initialStatus = payment.getStatus() == null ? -1 : payment.getStatus();
        if (amountMismatch(payment.getAmount(), totalAmount)) {
            // 已成功/已退款等终态不得被异常金额覆盖，只记录审计，避免破坏后续退款依据。
            if (initialStatus == PaymentStatus.CREATED) {
                paymentMapper.markAbnormal(paymentNo);
            }
            audit(paymentNo, tradeNo, tradeStatus, totalAmount, true, "AMOUNT_MISMATCH", raw);
            log.error("支付金额不一致: paymentNo={}, expected={}, actual={}",
                    paymentNo, payment.getAmount(), totalAmount);
            // 终态只记录审计并确认收到，避免渠道对无法处理的异常金额无限重试。
            return initialStatus == PaymentStatus.CREATED
                    ? PaymentNotifyResult.retryableFailure("AMOUNT_MISMATCH")
                    : PaymentNotifyResult.success();
        }
        // 同一订单已有其他成功支付单时，本笔属于重复扣款：保留流水号并标记异常，
        // 避免撞唯一索引后无限重试，同时保证人工可按流水号退款。
        if (initialStatus == PaymentStatus.CREATED) {
            Payment otherSuccess = paymentMapper.findSuccessByOrderId(payment.getOrderId());
            if (otherSuccess != null && !otherSuccess.getPaymentNo().equals(paymentNo)) {
                paymentMapper.markAbnormalIfCreatedWithTradeNo(paymentNo, tradeNo);
                audit(paymentNo, tradeNo, tradeStatus, totalAmount, true, "DUPLICATE_PAYMENT", raw);
                log.error("订单已由其他支付单完成支付，本笔重复扣款需人工退款: paymentNo={}, orderId={}, paidPaymentNo={}",
                        paymentNo, payment.getOrderId(), otherSuccess.getPaymentNo());
                return PaymentNotifyResult.success();
            }
        }
        if (paymentMapper.markSuccessIfCreated(paymentNo, tradeNo) == 0) {
            Payment current = paymentMapper.findByPaymentNo(paymentNo);
            int currentStatus = current == null || current.getStatus() == null ? -1 : current.getStatus();
            if (currentStatus == PaymentStatus.SUCCESS) {
                audit(paymentNo, tradeNo, tradeStatus, totalAmount, true, "IDEMPOTENT", raw);
                return PaymentNotifyResult.success();
            }
            if (currentStatus == PaymentStatus.REFUNDED) {
                audit(paymentNo, tradeNo, tradeStatus, totalAmount, true, "REFUNDED_NO_ACTION", raw);
                return PaymentNotifyResult.success();
            }
            if (currentStatus == PaymentStatus.CLOSED) {
                Order cancelled = orderMapper.findById(payment.getOrderId());
                if (cancelled != null && cancelled.getStatus() != null
                        && cancelled.getStatus() == OrderStatus.CANCELLED) {
                    paymentMapper.markAbnormalWithTradeNo(paymentNo, tradeNo);
                    audit(paymentNo, tradeNo, tradeStatus, totalAmount, true, "ORDER_CANCELLED", raw);
                    log.error("已取消订单收到支付成功回调，需人工处理: paymentNo={}, orderId={}",
                            paymentNo, payment.getOrderId());
                    return PaymentNotifyResult.success();
                }
            }
            audit(paymentNo, tradeNo, tradeStatus, totalAmount, true, "PAYMENT_STATE_CONFLICT", raw);
            return PaymentNotifyResult.retryableFailure("PAYMENT_STATE_CONFLICT");
        }
        if (orderMapper.updateStatusIfCurrent(payment.getOrderId(),
                OrderStatus.PENDING_PAYMENT, OrderStatus.PAID) == 1) {
            couponService.redeemForOrder(payment.getOrderId());
            audit(paymentNo, tradeNo, tradeStatus, totalAmount, true, "SUCCESS", raw);
            log.info("Payment succeeded: paymentNo={}, orderId={}", paymentNo, payment.getOrderId());
            return PaymentNotifyResult.success();
        }
        Order order = orderMapper.findById(payment.getOrderId());
        int orderStatus = order == null || order.getStatus() == null ? -1 : order.getStatus();
        if (orderStatus == OrderStatus.PAID) {
            audit(paymentNo, tradeNo, tradeStatus, totalAmount, true, "IDEMPOTENT", raw);
            return PaymentNotifyResult.success();
        }
        if (orderStatus == OrderStatus.CANCELLED) {
            paymentMapper.markAbnormalWithTradeNo(paymentNo, tradeNo);
            audit(paymentNo, tradeNo, tradeStatus, totalAmount, true, "ORDER_CANCELLED", raw);
            log.error("已取消订单收到支付成功回调，需人工处理: paymentNo={}, orderId={}",
                    paymentNo, payment.getOrderId());
            return PaymentNotifyResult.success();
        }
        paymentMapper.markAbnormal(paymentNo);
        audit(paymentNo, tradeNo, tradeStatus, totalAmount, true, "ORDER_STATE_CONFLICT", raw);
        return PaymentNotifyResult.retryableFailure("ORDER_STATE_CONFLICT");
    }

    /** 与退款/订单状态变更保持"订单 -> 支付单"的加锁顺序，避免并发死锁 */
    private void lockOrderBeforePayment(String paymentNo) {
        Payment snapshot = paymentMapper.findByPaymentNo(paymentNo);
        if (snapshot != null && snapshot.getOrderId() != null) {
            orderMapper.findByIdForUpdate(snapshot.getOrderId());
        }
    }

    private Payment requireVisible(Long userId, boolean admin, String paymentNo) {
        Payment payment = paymentMapper.findByPaymentNo(paymentNo);
        if (payment == null || (!admin && !payment.getUserId().equals(userId))) {
            throw BusinessException.notFound("支付单不存在或无权访问");
        }
        return payment;
    }

    private boolean amountMismatch(BigDecimal expected, String actual) {
        if (actual == null || actual.trim().isEmpty()) {
            return true;
        }
        try {
            return new BigDecimal(actual.trim()).compareTo(expected) != 0;
        } catch (NumberFormatException ex) {
            return true;
        }
    }

    private void audit(String paymentNo, String tradeNo, String tradeStatus, String totalAmount,
                       boolean verified, String processResult, String rawParams) {
        PaymentNotifyLog entry = new PaymentNotifyLog();
        entry.setPaymentNo(paymentNo);
        entry.setChannelTradeNo(tradeNo);
        entry.setTradeStatus(tradeStatus);
        entry.setTotalAmount(totalAmount);
        entry.setSignVerified(verified ? 1 : 0);
        entry.setProcessResult(processResult);
        entry.setRawParams(rawParams);
        try {
            auditTemplate.executeWithoutResult(status -> paymentNotifyLogMapper.insert(entry));
        } catch (RuntimeException ex) {
            log.warn("写入支付回调审计日志失败: paymentNo={}, result={}", paymentNo, processResult, ex);
        }
    }

    private String rawParams(Map<String, String> params) {
        StringBuilder builder = new StringBuilder();
        for (Map.Entry<String, String> entry : new TreeMap<>(params).entrySet()) {
            if ("sign".equals(entry.getKey())) {
                continue;
            }
            if (builder.length() > 0) {
                builder.append('&');
            }
            builder.append(entry.getKey()).append('=').append(entry.getValue());
        }
        return builder.toString();
    }

    private String generatePaymentNo() {
        return "PAY" + System.currentTimeMillis()
                + UUID.randomUUID().toString().replace("-", "").substring(0, 8).toUpperCase();
    }
}
