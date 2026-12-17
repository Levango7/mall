package com.example.ecommerce.service.impl;

import com.example.ecommerce.cache.ProductCatalogCache;
import com.example.ecommerce.dto.OrderStatus;
import com.example.ecommerce.entity.Order;
import com.example.ecommerce.entity.OrderItem;
import com.example.ecommerce.mapper.OrderItemMapper;
import com.example.ecommerce.mapper.OrderMapper;
import com.example.ecommerce.mapper.PaymentMapper;
import com.example.ecommerce.mapper.ProductMapper;
import com.example.ecommerce.mapper.ProductSkuMapper;
import com.example.ecommerce.service.CouponService;
import com.example.ecommerce.service.OrderTimeoutService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.Date;
import java.util.List;

@Service
public class OrderTimeoutServiceImpl implements OrderTimeoutService {
    private static final Logger log = LoggerFactory.getLogger(OrderTimeoutServiceImpl.class);
    private static final int DEFAULT_BATCH_SIZE = 100;
    private static final int MAX_BATCH_SIZE = 500;

    private final OrderMapper orderMapper;
    private final OrderItemMapper orderItemMapper;
    private final ProductMapper productMapper;
    private final ProductSkuMapper productSkuMapper;
    private final PaymentMapper paymentMapper;
    private final CouponService couponService;
    private final ProductCatalogCache productCatalogCache;
    private final TransactionTemplate transactionTemplate;
    private final long timeoutMillis;

    public OrderTimeoutServiceImpl(OrderMapper orderMapper, OrderItemMapper orderItemMapper,
                                   ProductMapper productMapper, ProductSkuMapper productSkuMapper,
                                   PaymentMapper paymentMapper, CouponService couponService,
                                   ProductCatalogCache productCatalogCache,
                                   PlatformTransactionManager transactionManager,
                                   @Value("${app.order.timeout-minutes:30}") long timeoutMinutes) {
        this.orderMapper = orderMapper;
        this.orderItemMapper = orderItemMapper;
        this.productMapper = productMapper;
        this.productSkuMapper = productSkuMapper;
        this.paymentMapper = paymentMapper;
        this.couponService = couponService;
        this.productCatalogCache = productCatalogCache;
        this.transactionTemplate = new TransactionTemplate(transactionManager);
        this.timeoutMillis = Math.max(timeoutMinutes, 1) * 60L * 1000L;
    }

    @Override
    public int closeExpiredOrders(int batchSize) {
        int limit = batchSize <= 0 ? DEFAULT_BATCH_SIZE : Math.min(batchSize, MAX_BATCH_SIZE);
        Date expireBefore = new Date(System.currentTimeMillis() - timeoutMillis);
        List<Long> orderIds = orderMapper.findExpiredPendingOrderIds(expireBefore, limit);
        int closed = 0;
        for (Long orderId : orderIds) {
            try {
                Boolean result = transactionTemplate.execute(status -> closeOne(orderId));
                if (Boolean.TRUE.equals(result)) {
                    closed++;
                }
            } catch (RuntimeException ex) {
                // 单笔失败不影响后续订单，下一轮扫描会重试
                log.warn("订单超时关单失败: orderId={}", orderId, ex);
            }
        }
        if (closed > 0) {
            log.info("订单超时自动关单完成: closed={}", closed);
        }
        return closed;
    }

    @Override
    public boolean closeIfExpired(Long orderId) {
        if (orderId == null) {
            return false;
        }
        Boolean result = transactionTemplate.execute(status -> closeOne(orderId));
        return Boolean.TRUE.equals(result);
    }

    /**
     * 在事务内关闭单笔订单。先锁订单，与支付回调、退款保持相同的加锁顺序，
     * 避免"关单释放库存"和"支付成功推进订单"并发交错。
     */
    private boolean closeOne(Long orderId) {
        Order order = orderMapper.findByIdForUpdate(orderId);
        if (order == null || order.getStatus() == null
                || order.getStatus() != OrderStatus.PENDING_PAYMENT) {
            return false;
        }
        if (!isExpired(order)) {
            return false;
        }
        if (orderMapper.updateStatusIfCurrent(orderId, OrderStatus.PENDING_PAYMENT,
                OrderStatus.CANCELLED) != 1) {
            return false;
        }
        for (OrderItem item : orderItemMapper.findByOrderId(orderId)) {
            if (item.getSkuId() != null) {
                productSkuMapper.increaseStock(item.getSkuId(), item.getQuantity());
            } else {
                productMapper.increaseStock(item.getProductId(), item.getQuantity());
            }
            productCatalogCache.evictProduct(item.getProductId());
        }
        couponService.releaseForOrder(orderId);
        // 关闭未完成支付单，降低关单后仍收到支付成功回调的概率；若仍发生则由回调标记异常人工退款
        paymentMapper.closePendingByOrderId(orderId);
        log.info("订单超时已关闭并释放库存: orderId={}, orderNo={}", orderId, order.getOrderNo());
        return true;
    }

    @Override
    public boolean isExpired(Order order) {
        Date deadline = deadlineOf(order);
        return deadline != null && deadline.getTime() <= System.currentTimeMillis();
    }

    @Override
    public Date deadlineOf(Order order) {
        if (order == null || order.getCreateTime() == null) {
            return null;
        }
        return new Date(order.getCreateTime().getTime() + timeoutMillis);
    }
}
