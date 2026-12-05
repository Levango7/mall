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
import com.example.ecommerce.payment.MockPaymentGateway;
import com.example.ecommerce.payment.PaymentGateway;
import com.example.ecommerce.payment.PaymentGatewayProperties;
import com.example.ecommerce.payment.PaymentLaunchCommand;
import com.example.ecommerce.payment.PaymentLaunchResult;
import com.example.ecommerce.payment.PaymentQueryResult;
import com.example.ecommerce.payment.PaymentUrls;
import com.example.ecommerce.service.PaymentService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestTemplate;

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
    private final PaymentGateway gateway;
    private final PaymentGatewayProperties properties;
    private final TransactionTemplate transactionTemplate;
    private final TransactionTemplate auditTemplate;
    private final RestTemplate restTemplate = new RestTemplate();

    public PaymentServiceImpl(PaymentMapper paymentMapper, PaymentNotifyLogMapper paymentNotifyLogMapper,
                              OrderMapper orderMapper, PaymentGateway gateway,
                              PaymentGatewayProperties properties,
                              PlatformTransactionManager transactionManager) {
        this.paymentMapper = paymentMapper;
        this.paymentNotifyLogMapper = paymentNotifyLogMapper;
        this.orderMapper = orderMapper;
        this.gateway = gateway;
        this.properties = properties;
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
        Payment payment = paymentMapper.findByUserIdAndIdempotencyKey(userId, request.getIdempotencyKey());
        if (payment == null) {
            if (order.getStatus() == null || order.getStatus() != OrderStatus.PENDING_PAYMENT) {
                throw BusinessException.conflict("ORDER_NOT_PAYABLE", "只有待支付订单可以发起支付");
            }
            payment = paymentMapper.findReusableByOrderId(order.getId());
            if (payment == null) {
                Payment created = new Payment();
                created.setPaymentNo(generatePaymentNo());
                created.setOrderId(order.getId());
                created.setUserId(userId);
                created.setProvider(gateway.provider());
                created.setAmount(order.getTotalAmount());
                created.setStatus(PaymentStatus.CREATED);
                created.setIdempotencyKey(request.getIdempotencyKey());
                created.setExpireTime(new Date(System.currentTimeMillis()
                        + properties.getExpireMinutes() * 60L * 1000L));
                paymentMapper.insert(created);
                payment = created;
                log.info("Payment created: paymentNo={}, orderId={}, amount={}",
                        payment.getPaymentNo(), order.getId(), payment.getAmount());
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
        Order order = orderMapper.findById(payment.getOrderId());
        if (order == null) {
            throw BusinessException.notFound("订单不存在");
        }
        PaymentLaunchCommand command = new PaymentLaunchCommand(order.getId(), order.getOrderNo(),
                payment.getPaymentNo(), payment.getAmount(), "订单 " + order.getOrderNo(),
                urls.getNotifyUrl(), urls.getReturnUrl(), urls.getContextPath(),
                properties.getExpireMinutes(), csrfToken);
        PaymentLaunchResult result = gateway.launch(command);
        if (result.getFormHtml() == null) {
            throw new IllegalStateException("支付渠道未返回收银台内容");
        }
        return result.getFormHtml();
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
            applyQueryResult(paymentNo, "source=sync");
            payment = paymentMapper.findByPaymentNo(paymentNo);
        }
        return PaymentView.from(payment, orderMapper.findById(payment.getOrderId()), null);
    }

    @Override
    public PaymentNotifyResult handleNotify(Map<String, String> params) {
        Map<String, String> safe = params == null ? Collections.emptyMap() : params;
        String paymentNo = safe.get("out_trade_no");
        String tradeNo = safe.get("trade_no");
        String tradeStatus = safe.get("trade_status");
        String totalAmount = safe.get("total_amount");
        String raw = rawParams(safe);

        boolean verified;
        try {
            verified = gateway.verifySignature(safe);
        } catch (RuntimeException ex) {
            log.warn("支付回调验签异常: paymentNo={}", paymentNo, ex);
            verified = false;
        }
        if (!verified) {
            audit(paymentNo, tradeNo, tradeStatus, totalAmount, false, "SIGN_INVALID", raw);
            return PaymentNotifyResult.rejected();
        }
        if (!gateway.appId().equals(safe.get("app_id"))) {
            audit(paymentNo, tradeNo, tradeStatus, totalAmount, true, "APP_ID_MISMATCH", raw);
            return PaymentNotifyResult.rejected();
        }
        try {
            PaymentNotifyResult result = transactionTemplate.execute(status -> {
                lockOrderBeforePayment(paymentNo);
                Payment payment = paymentMapper.findByPaymentNoForUpdate(paymentNo);
                if (payment == null) {
                    audit(paymentNo, tradeNo, tradeStatus, totalAmount, true, "UNKNOWN_PAYMENT", raw);
                    return PaymentNotifyResult.failure();
                }
                if (!SUCCESS_TRADE_STATUSES.contains(tradeStatus)) {
                    if (TRADE_CLOSED.equals(tradeStatus)) {
                        paymentMapper.markClosedIfCreated(paymentNo);
                    }
                    audit(paymentNo, tradeNo, tradeStatus, totalAmount, true, "NO_ACTION", raw);
                    return PaymentNotifyResult.success();
                }
                return applyPaid(payment, tradeNo, tradeStatus, totalAmount, raw);
            });
            return result == null ? PaymentNotifyResult.failure() : result;
        } catch (RuntimeException ex) {
            log.error("处理支付回调失败: paymentNo={}", paymentNo, ex);
            audit(paymentNo, tradeNo, tradeStatus, totalAmount, true, "PROCESS_ERROR", raw);
            return PaymentNotifyResult.failure();
        }
    }

    @Override
    public String handleReturn(Map<String, String> params, PaymentUrls urls) {
        Map<String, String> safe = params == null ? Collections.emptyMap() : params;
        String paymentNo = safe.get("out_trade_no");
        if (paymentNo == null || paymentNo.trim().isEmpty()) {
            return urls.getContextPath() + "/index.html";
        }
        if (gateway.verifySignature(safe)) {
            try {
                applyQueryResult(paymentNo, "source=return");
            } catch (RuntimeException ex) {
                log.warn("同步跳转处理失败: paymentNo={}", paymentNo, ex);
            }
        } else {
            log.warn("同步跳转验签失败，仅跳转结果页: paymentNo={}", paymentNo);
        }
        return urls.paymentPageUrl(paymentNo);
    }

    @Override
    public void mockConfirm(Long userId, String paymentNo, PaymentUrls urls) {
        if (!(gateway instanceof MockPaymentGateway)) {
            throw BusinessException.conflict("MOCK_PAYMENT_DISABLED", "当前支付渠道不支持模拟支付");
        }
        MockPaymentGateway mock = (MockPaymentGateway) gateway;
        Payment payment = paymentMapper.findByPaymentNo(paymentNo);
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
            handleNotify(notify);
            return;
        }
        MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
        notify.forEach(form::add);
        String reply = restTemplate.postForObject(urls.getNotifyUrl(), form, String.class);
        if (!PaymentNotifyResult.SUCCESS.equals(reply)) {
            throw BusinessException.conflict("PAYMENT_NOTIFY_FAILED", "模拟支付回调处理失败");
        }
    }

    @Override
    public void closePendingByOrderId(Long orderId) {
        paymentMapper.closePendingByOrderId(orderId);
    }

    private void applyQueryResult(String paymentNo, String source) {
        PaymentQueryResult query = gateway.query(paymentNo);
        if (query == null || !SUCCESS_TRADE_STATUSES.contains(query.getTradeStatus())) {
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

    private PaymentNotifyResult applyPaid(Payment payment, String tradeNo, String tradeStatus,
                                          String totalAmount, String raw) {
        String paymentNo = payment.getPaymentNo();
        if (amountMismatch(payment.getAmount(), totalAmount)) {
            paymentMapper.markAbnormal(paymentNo);
            audit(paymentNo, tradeNo, tradeStatus, totalAmount, true, "AMOUNT_MISMATCH", raw);
            log.error("支付金额不一致: paymentNo={}, expected={}, actual={}",
                    paymentNo, payment.getAmount(), totalAmount);
            return PaymentNotifyResult.failure();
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
            return PaymentNotifyResult.failure();
        }
        if (orderMapper.updateStatusIfCurrent(payment.getOrderId(),
                OrderStatus.PENDING_PAYMENT, OrderStatus.PAID) == 1) {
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
        return PaymentNotifyResult.failure();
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
