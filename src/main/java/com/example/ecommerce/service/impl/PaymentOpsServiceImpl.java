package com.example.ecommerce.service.impl;

import com.example.ecommerce.common.BusinessException;
import com.example.ecommerce.dto.PaymentOpsDetailView;
import com.example.ecommerce.dto.PaymentOpsView;
import com.example.ecommerce.dto.PaymentProviderSummary;
import com.example.ecommerce.dto.PaymentStatus;
import com.example.ecommerce.dto.PaymentSummaryView;
import com.example.ecommerce.entity.Payment;
import com.example.ecommerce.entity.PaymentNotifyLog;
import com.example.ecommerce.mapper.PaymentMapper;
import com.example.ecommerce.mapper.PaymentNotifyLogMapper;
import com.example.ecommerce.payment.PaymentGatewayRegistry;
import com.example.ecommerce.service.PaymentOpsService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
public class PaymentOpsServiceImpl implements PaymentOpsService {
    private static final Logger log = LoggerFactory.getLogger(PaymentOpsServiceImpl.class);
    private static final int DEFAULT_LIMIT = 100;
    private static final int MAX_LIMIT = 5000;
    private static final int NOTIFY_LOG_LIMIT = 50;

    private final PaymentMapper paymentMapper;
    private final PaymentNotifyLogMapper paymentNotifyLogMapper;
    private final TransactionTemplate transactionTemplate;

    public PaymentOpsServiceImpl(PaymentMapper paymentMapper,
                                 PaymentNotifyLogMapper paymentNotifyLogMapper,
                                 PlatformTransactionManager transactionManager) {
        this.paymentMapper = paymentMapper;
        this.paymentNotifyLogMapper = paymentNotifyLogMapper;
        this.transactionTemplate = new TransactionTemplate(transactionManager);
    }

    @Override
    public List<PaymentOpsView> list(Integer status, String provider, String keyword, Integer limit) {
        if (status != null && (status < PaymentStatus.CREATED || status > PaymentStatus.REFUNDED)) {
            throw BusinessException.badRequest("支付状态不合法");
        }
        String normalizedProvider = PaymentGatewayRegistry.normalize(provider);
        String normalizedKeyword = keyword == null ? null : keyword.trim();
        if (normalizedKeyword != null && normalizedKeyword.isEmpty()) {
            normalizedKeyword = null;
        }
        if (normalizedKeyword != null && normalizedKeyword.length() > 64) {
            throw BusinessException.badRequest("搜索关键字过长");
        }
        int effectiveLimit = limit == null || limit <= 0 ? DEFAULT_LIMIT : Math.min(limit, MAX_LIMIT);
        List<PaymentOpsView> views = paymentMapper.findOps(status,
                normalizedProvider.isEmpty() ? null : normalizedProvider,
                normalizedKeyword, effectiveLimit);
        views.forEach(this::decorate);
        return views;
    }

    @Override
    public PaymentOpsDetailView detail(String paymentNo) {
        PaymentOpsView payment = paymentMapper.findOpsByPaymentNo(paymentNo);
        if (payment == null) {
            throw BusinessException.notFound("支付单不存在");
        }
        decorate(payment);
        List<PaymentNotifyLog> notifyLogs =
                paymentNotifyLogMapper.findByPaymentNo(paymentNo, NOTIFY_LOG_LIMIT);
        return new PaymentOpsDetailView(payment, notifyLogs);
    }

    @Override
    public PaymentOpsView review(String paymentNo, Long operatorId, String remark) {
        String normalizedRemark = remark == null ? null : remark.trim();
        PaymentOpsView result = transactionTemplate.execute(status -> {
            Payment payment = paymentMapper.findByPaymentNoForUpdate(paymentNo);
            if (payment == null) {
                throw BusinessException.notFound("支付单不存在");
            }
            if (payment.getStatus() == null || payment.getStatus() != PaymentStatus.ABNORMAL) {
                throw BusinessException.conflict("PAYMENT_NOT_ABNORMAL", "只有异常支付单可以人工处理");
            }
            if (payment.getReviewStatus() != null && payment.getReviewStatus() == 1) {
                throw BusinessException.conflict("PAYMENT_ALREADY_REVIEWED", "该异常支付单已处理");
            }
            if (paymentMapper.markReviewed(paymentNo, normalizedRemark, operatorId) != 1) {
                throw BusinessException.conflict("PAYMENT_ALREADY_REVIEWED", "该异常支付单已处理");
            }
            PaymentOpsView view = paymentMapper.findOpsByPaymentNo(paymentNo);
            decorate(view);
            return view;
        });
        if (result == null) {
            throw new IllegalStateException("支付单人工处理事务未返回结果");
        }
        log.info("异常支付单已人工标记处理: paymentNo={}, operatorId={}", paymentNo, operatorId);
        return result;
    }

    @Override
    public PaymentSummaryView summary(Date from, Date to) {
        if (from == null || to == null || !from.before(to)) {
            throw BusinessException.badRequest("对账时间范围不合法");
        }
        List<PaymentProviderSummary> paid = paymentMapper.summarizePaid(from, to);
        List<PaymentProviderSummary> refunded = paymentMapper.summarizeRefunded(from, to);

        Map<String, PaymentProviderSummary> merged = new LinkedHashMap<>();
        for (PaymentProviderSummary row : paid) {
            PaymentProviderSummary item = merged.computeIfAbsent(row.getProvider(),
                    key -> newProviderSummary(key));
            item.setPaidCount(row.getPaidCount());
            item.setPaidAmount(row.getPaidAmount());
        }
        for (PaymentProviderSummary row : refunded) {
            PaymentProviderSummary item = merged.computeIfAbsent(row.getProvider(),
                    key -> newProviderSummary(key));
            item.setRefundedCount(row.getRefundedCount());
            item.setRefundedAmount(row.getRefundedAmount());
        }

        PaymentSummaryView view = new PaymentSummaryView();
        view.setFrom(from);
        view.setTo(to);
        int paidCount = 0;
        int refundedCount = 0;
        BigDecimal paidAmount = BigDecimal.ZERO;
        BigDecimal refundedAmount = BigDecimal.ZERO;
        for (PaymentProviderSummary item : merged.values()) {
            paidCount += item.getPaidCount();
            refundedCount += item.getRefundedCount();
            paidAmount = paidAmount.add(item.getPaidAmount());
            refundedAmount = refundedAmount.add(item.getRefundedAmount());
        }
        view.setPaidCount(paidCount);
        view.setPaidAmount(paidAmount);
        view.setRefundedCount(refundedCount);
        view.setRefundedAmount(refundedAmount);
        view.setAbnormalCount(paymentMapper.countAbnormalBetween(from, to));
        view.setPendingReviewCount(paymentMapper.countPendingReview());
        view.setProviders(new ArrayList<>(merged.values()));
        return view;
    }

    private PaymentProviderSummary newProviderSummary(String provider) {
        PaymentProviderSummary item = new PaymentProviderSummary();
        item.setProvider(provider);
        return item;
    }

    private void decorate(PaymentOpsView view) {
        if (view != null) {
            view.setStatusText(PaymentStatus.textOf(view.getStatus()));
        }
    }
}
