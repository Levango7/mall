package com.example.ecommerce.service.impl;

import com.example.ecommerce.cache.ProductCatalogCache;
import com.example.ecommerce.common.BusinessException;
import com.example.ecommerce.common.MoneyAllocator;
import com.example.ecommerce.dto.CartItemView;
import com.example.ecommerce.dto.CouponApplyView;
import com.example.ecommerce.dto.CreateOrderRequest;
import com.example.ecommerce.dto.OrderCreateView;
import com.example.ecommerce.dto.OrderDetailView;
import com.example.ecommerce.dto.OrderItemView;
import com.example.ecommerce.dto.OrderStatus;
import com.example.ecommerce.dto.OrderPaymentView;
import com.example.ecommerce.dto.PageView;
import com.example.ecommerce.dto.UpdateOrderAddressRequest;
import com.example.ecommerce.entity.Order;
import com.example.ecommerce.entity.OrderItem;
import com.example.ecommerce.entity.Payment;
import com.example.ecommerce.entity.ProductReview;
import com.example.ecommerce.entity.ProductSkuSpec;
import com.example.ecommerce.mapper.OrderItemMapper;
import com.example.ecommerce.mapper.OrderMapper;
import com.example.ecommerce.mapper.PaymentMapper;
import com.example.ecommerce.mapper.ProductMapper;
import com.example.ecommerce.mapper.ProductReviewMapper;
import com.example.ecommerce.mapper.ProductSkuMapper;
import com.example.ecommerce.mapper.RefundItemMapper;
import com.example.ecommerce.mapper.RefundMapper;
import com.example.ecommerce.mq.OrderTimeoutPublisher;
import com.example.ecommerce.service.CartService;
import com.example.ecommerce.service.CouponService;
import com.example.ecommerce.service.OrderService;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
public class OrderServiceImpl implements OrderService {
    private static final Logger log = LoggerFactory.getLogger(OrderServiceImpl.class);
    private static final int SKU_NAME_MAX_LENGTH = 200;

    private final OrderMapper orderMapper;
    private final OrderItemMapper orderItemMapper;
    private final ProductMapper productMapper;
    private final ProductSkuMapper productSkuMapper;
    private final PaymentMapper paymentMapper;
    private final RefundMapper refundMapper;
    private final RefundItemMapper refundItemMapper;
    private final ProductReviewMapper productReviewMapper;
    private final CartService cartService;
    private final CouponService couponService;
    private final ProductCatalogCache productCatalogCache;
    private final OrderTimeoutPublisher orderTimeoutPublisher;
    private final TransactionTemplate transactionTemplate;
    private final ObjectMapper objectMapper;
    private final long timeoutMinutes;
    private final long completedRefundDays;

    public OrderServiceImpl(OrderMapper orderMapper, OrderItemMapper orderItemMapper,
                            ProductMapper productMapper, ProductSkuMapper productSkuMapper,
                            PaymentMapper paymentMapper,
                            RefundMapper refundMapper,
                            RefundItemMapper refundItemMapper,
                            ProductReviewMapper productReviewMapper,
                            CartService cartService,
                            CouponService couponService,
                            ProductCatalogCache productCatalogCache,
                            OrderTimeoutPublisher orderTimeoutPublisher,
                            PlatformTransactionManager transactionManager,
                            ObjectMapper objectMapper,
                            @Value("${app.order.timeout-minutes:30}") long timeoutMinutes,
                            @Value("${app.after-sale.completed-days:7}") long completedRefundDays) {
        this.orderMapper = orderMapper;
        this.orderItemMapper = orderItemMapper;
        this.productMapper = productMapper;
        this.productSkuMapper = productSkuMapper;
        this.paymentMapper = paymentMapper;
        this.refundMapper = refundMapper;
        this.refundItemMapper = refundItemMapper;
        this.productReviewMapper = productReviewMapper;
        this.cartService = cartService;
        this.couponService = couponService;
        this.productCatalogCache = productCatalogCache;
        this.orderTimeoutPublisher = orderTimeoutPublisher;
        this.transactionTemplate = new TransactionTemplate(transactionManager);
        this.objectMapper = objectMapper;
        this.timeoutMinutes = timeoutMinutes;
        this.completedRefundDays = Math.max(completedRefundDays, 0);
    }

    @Override
    public OrderDetailView getForUser(Long userId, Long orderId, boolean admin) {
        Order order = admin ? orderMapper.findById(orderId) : orderMapper.findByUserIdAndId(userId, orderId);
        if (order == null) {
            throw BusinessException.notFound("订单不存在或无权访问");
        }
        return toDetail(order);
    }

    @Override
    public List<OrderDetailView> listForUser(Long userId, boolean admin) {
        List<Order> orders = admin ? orderMapper.findAll() : orderMapper.findByUserId(userId);
        return toDetails(orders);
    }

    @Override
    public PageView<OrderDetailView> pageForUser(Long userId, boolean admin, int page, int size,
                                                 Integer status, Long userIdFilter) {
        int safePage = Math.max(page, 1);
        int safeSize = Math.min(Math.max(size, 1), 50);
        int offset = (safePage - 1) * safeSize;
        List<Order> orders;
        long total;
        if (admin) {
            orders = orderMapper.findPageAll(status, userIdFilter, offset, safeSize);
            total = orderMapper.countAll(status, userIdFilter);
        } else {
            orders = orderMapper.findPageByUserId(userId, status, offset, safeSize);
            total = orderMapper.countByUserId(userId, status);
        }
        return new PageView<>(toDetails(orders), safePage, safeSize, total);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public OrderDetailView updateAddress(Long userId, Long orderId,
                                         UpdateOrderAddressRequest request) {
        Order order = orderMapper.findByUserIdAndId(userId, orderId);
        if (order == null) {
            throw BusinessException.notFound("订单不存在或无权访问");
        }
        if (order.getStatus() == null || order.getStatus() != OrderStatus.PENDING_PAYMENT) {
            throw BusinessException.conflict("ORDER_STATUS_CHANGED", "仅待支付订单可修改收货信息");
        }
        if (orderMapper.updateRecipient(orderId, userId, request.getRecipientName(),
                request.getRecipientPhone(), request.getRecipientAddress()) != 1) {
            throw BusinessException.conflict("ORDER_STATUS_CHANGED", "订单状态已变化，请刷新后重试");
        }
        return getForUser(userId, orderId, false);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public int rebuy(Long userId, Long orderId) {
        Order order = orderMapper.findByUserIdAndId(userId, orderId);
        if (order == null) {
            throw BusinessException.notFound("订单不存在或无权访问");
        }
        int added = 0;
        for (OrderItem item : orderItemMapper.findByOrderId(orderId)) {
            try {
                if (item.getSkuId() != null) {
                    cartService.addToCart(userId, item.getProductId(), item.getSkuId(),
                            item.getQuantity());
                } else {
                    cartService.addToCart(userId, item.getProductId(), item.getQuantity());
                }
                added++;
            } catch (BusinessException ex) {
                // 商品下架或库存不足时跳过该商品，其它商品继续加入购物车
                log.info("Skip rebuy item: orderId={}, productId={}, skuId={}, reason={}",
                        orderId, item.getProductId(), item.getSkuId(), ex.getMessage());
            }
        }
        if (added == 0) {
            throw BusinessException.conflict("REBUY_UNAVAILABLE", "订单商品均已下架或库存不足");
        }
        return added;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void deleteForUser(Long userId, Long orderId) {
        Order order = orderMapper.findByUserIdAndId(userId, orderId);
        if (order == null) {
            throw BusinessException.notFound("订单不存在或无权访问");
        }
        int status = order.getStatus() == null ? -1 : order.getStatus();
        if (status != OrderStatus.CANCELLED && status != OrderStatus.COMPLETED
                && status != OrderStatus.REFUNDED) {
            throw BusinessException.conflict("ORDER_STATUS_NOT_ALLOW_DELETE",
                    "仅已完成、已取消或已退款订单可删除");
        }
        if (orderMapper.markDeleted(orderId, userId) != 1) {
            throw BusinessException.conflict("ORDER_DELETED", "订单已删除");
        }
    }

    @Override
    public OrderCreateView createFromCart(Long userId, CreateOrderRequest request) {
        Order existing = orderMapper.findByIdempotencyKey(userId, request.getIdempotencyKey());
        if (existing != null) {
            return createView(existing);
        }
        try {
            OrderCreateView created = transactionTemplate.execute(
                    status -> doCreateFromCart(userId, request));
            if (created == null) {
                throw new IllegalStateException("订单事务未返回结果");
            }
            // 事务已提交后再发延迟关单消息，消费者不会读到未提交订单；发送失败不阻断下单
            orderTimeoutPublisher.publishTimeout(created.getOrderId());
            return created;
        } catch (RuntimeException ex) {
            Order concurrent = orderMapper.findByIdempotencyKey(userId, request.getIdempotencyKey());
            if (concurrent != null) {
                log.info("Idempotent order recovered after concurrent conflict: orderId={}, userId={}",
                        concurrent.getId(), userId);
                orderTimeoutPublisher.publishTimeout(concurrent.getId());
                return createView(concurrent);
            }
            throw ex;
        }
    }

    private OrderCreateView doCreateFromCart(Long userId, CreateOrderRequest request) {
        Order existing = orderMapper.findByIdempotencyKey(userId, request.getIdempotencyKey());
        if (existing != null) {
            return createView(existing);
        }

        List<CartItemView> carts = cartService.getCheckoutItems(userId, request.getCartIds());
        Map<Long, Map<String, String>> skuSpecSnapshots = loadSkuSpecSnapshots(carts);
        BigDecimal total = BigDecimal.ZERO;
        List<OrderItem> orderItems = new ArrayList<>();
        for (CartItemView cart : carts) {
            if (!cart.isAvailable()) {
                throw BusinessException.conflict("CART_ITEM_UNAVAILABLE",
                        (cart.getProductName() == null ? "所选商品" : cart.getProductName())
                                + "：" + cart.getUnavailableReason());
            }
            if (cart.getSkuId() != null) {
                if (productSkuMapper.decreaseStock(cart.getSkuId(), cart.getProductId(),
                        cart.getQuantity()) != 1) {
                    throw BusinessException.conflict("INSUFFICIENT_STOCK",
                            (cart.getProductName() == null ? "商品" : cart.getProductName()) + "库存不足");
                }
            } else if (productMapper.decreaseStock(cart.getProductId(), cart.getQuantity()) != 1) {
                throw BusinessException.conflict("INSUFFICIENT_STOCK",
                        (cart.getProductName() == null ? "商品" : cart.getProductName()) + "库存不足");
            }
            OrderItem item = new OrderItem();
            item.setProductId(cart.getProductId());
            item.setProductName(cart.getProductName());
            item.setSkuId(cart.getSkuId());
            if (cart.getSkuId() != null) {
                item.setSkuCode(cart.getSkuCode());
                item.setSkuName(buildSkuName(cart));
                item.setSkuSpec(toJson(skuSpecSnapshots.get(cart.getSkuId())));
                item.setSkuImage(cart.getImage());
            }
            item.setPrice(cart.getPrice());
            item.setQuantity(cart.getQuantity());
            orderItems.add(item);
            total = total.add(cart.getPrice().multiply(BigDecimal.valueOf(cart.getQuantity())));
        }

        BigDecimal discountAmount = BigDecimal.ZERO;
        String couponNo = null;
        CouponApplyView appliedCoupon = null;
        if (request.getUserCouponId() != null) {
            appliedCoupon = couponService.validateForOrder(userId, request.getUserCouponId(), carts);
            discountAmount = appliedCoupon.getDiscountAmount();
            couponNo = appliedCoupon.getCouponNo();
        }
        BigDecimal payableAmount = total.subtract(discountAmount).max(BigDecimal.ZERO);

        Order order = new Order();
        order.setUserId(userId);
        order.setGoodsAmount(total);
        order.setDiscountAmount(discountAmount);
        order.setCouponNo(couponNo);
        order.setTotalAmount(payableAmount);
        order.setRecipientName(request.getRecipientName().trim());
        order.setRecipientPhone(request.getRecipientPhone().trim());
        order.setRecipientAddress(request.getRecipientAddress().trim());
        order.setStatus(OrderStatus.PENDING_PAYMENT);
        order.setIdempotencyKey(request.getIdempotencyKey());
        order.setOrderNo("ORD" + System.currentTimeMillis()
                + UUID.randomUUID().toString().replace("-", "").substring(0, 8).toUpperCase());
        orderMapper.insert(order);

        if (appliedCoupon != null) {
            couponService.lockCouponForOrder(appliedCoupon.getUserCouponId(), order.getId(),
                    discountAmount);
        }

        allocateItemDiscounts(orderItems, discountAmount, appliedCoupon);
        for (OrderItem item : orderItems) {
            item.setOrderId(order.getId());
            orderItemMapper.insert(item);
        }
        cartService.deletePurchasedItems(userId, request.getCartIds());
        for (OrderItem item : orderItems) {
            // 扣减库存后失效商品详情/SKU 缓存，事务提交后执行
            productCatalogCache.evictProduct(item.getProductId());
        }
        log.info("Order created: orderId={}, userId={}, itemCount={}", order.getId(), userId, orderItems.size());
        return createView(order);
    }

    /**
     * 把优惠券分摊到订单明细。全场券按全部明细原价权重；范围券只分摊到适用商品。
     * 先对不适用明细赋 0，再对适用明细做最大余数法，尾差自然落在排序靠前的适用明细。
     */
    private void allocateItemDiscounts(List<OrderItem> items, BigDecimal discountAmount,
                                        CouponApplyView coupon) {
        long discountCents = MoneyAllocator.cents(discountAmount);
        if (discountCents == 0L) {
            items.forEach(item -> item.setDiscountAmount(BigDecimal.ZERO));
            return;
        }
        List<OrderItem> applicable = new ArrayList<>();
        for (OrderItem item : items) {
            boolean matches = coupon != null && coupon.getApplicableProductIds() != null
                    && item.getProductId() != null
                    && coupon.getApplicableProductIds().contains(item.getProductId());
            if (matches) {
                applicable.add(item);
            } else {
                item.setDiscountAmount(BigDecimal.ZERO);
            }
        }
        if (applicable.isEmpty()) {
            throw new IllegalStateException("优惠券有抵扣金额但没有可分摊明细");
        }
        List<Long> weights = new ArrayList<>();
        for (OrderItem item : applicable) {
            weights.add(MoneyAllocator.cents(item.getPrice()
                    .multiply(BigDecimal.valueOf(item.getQuantity()))));
        }
        long[] allocated = MoneyAllocator.allocate(weights, discountCents);
        for (int i = 0; i < applicable.size(); i++) {
            applicable.get(i).setDiscountAmount(MoneyAllocator.yuan(allocated[i]));
        }
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public OrderDetailView changeStatus(Long userId, boolean admin, Long orderId, String action) {
        return changeStatus(userId, admin, orderId, action, null, null);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public OrderDetailView changeStatus(Long userId, boolean admin, Long orderId, String action,
                                        String shippingCompany, String shippingNo) {
        Order order = admin ? orderMapper.findById(orderId) : orderMapper.findByUserIdAndId(userId, orderId);
        if (order == null) {
            throw BusinessException.notFound("订单不存在或无权操作");
        }
        // 锁定订单后再检查在途退款，与退款申请使用相同的加锁顺序，避免发货/确认收货与退款申请并发交错
        order = orderMapper.findByIdForUpdate(orderId);
        if (order == null) {
            throw BusinessException.notFound("订单不存在");
        }
        int current = order.getStatus();
        if (refundMapper.countInflightByOrderId(orderId) > 0) {
            throw BusinessException.conflict("REFUND_IN_PROGRESS", "订单存在处理中的退款，暂不可操作");
        }
        OrderStatus.Transition transition = OrderStatus.transitionFor(action, current, admin);
        int target = transition.getTargetStatus();
        String transitionAction = transition.getAction();
        if ("SHIP".equals(transitionAction)) {
            if (shippingCompany == null || shippingCompany.trim().isEmpty()
                    || shippingNo == null || shippingNo.trim().isEmpty()) {
                throw BusinessException.badRequest("发货需要填写物流公司和运单号");
            }
            if (orderMapper.markShipped(orderId, current, target,
                    shippingCompany.trim(), shippingNo.trim()) != 1) {
                throw BusinessException.conflict("ORDER_STATUS_CHANGED", "订单状态已变化，请刷新后重试");
            }
        } else if ("CONFIRM".equals(transitionAction)) {
            if (orderMapper.markCompleted(orderId, current, target) != 1) {
                throw BusinessException.conflict("ORDER_STATUS_CHANGED", "订单状态已变化，请刷新后重试");
            }
        } else if (orderMapper.updateStatusIfCurrent(orderId, current, target) != 1) {
            throw BusinessException.conflict("ORDER_STATUS_CHANGED", "订单状态已变化，请刷新后重试");
        }
        if ("CANCEL".equals(transitionAction)) {
            List<OrderItem> items = orderItemMapper.findByOrderId(orderId);
            for (OrderItem item : items) {
                restoreStock(item);
            }
            couponService.releaseForOrder(orderId);
            // 关闭该订单尚未完成的支付单，降低"取消后仍收到支付成功回调"的概率
            paymentMapper.closePendingByOrderId(orderId);
        }
        Order updated = orderMapper.findById(orderId);
        return toDetail(updated);
    }

    /** 取消/关单时按 SKU 或商品维度回补库存 */
    private void restoreStock(OrderItem item) {
        if (item.getSkuId() != null) {
            productSkuMapper.increaseStock(item.getSkuId(), item.getQuantity());
        } else {
            productMapper.increaseStock(item.getProductId(), item.getQuantity());
        }
        productCatalogCache.evictProduct(item.getProductId());
    }

    private Map<Long, Map<String, String>> loadSkuSpecSnapshots(List<CartItemView> carts) {
        List<Long> skuIds = carts.stream().map(CartItemView::getSkuId)
                .filter(Objects::nonNull).distinct().collect(Collectors.toList());
        Map<Long, Map<String, String>> snapshots = new HashMap<>();
        if (skuIds.isEmpty()) {
            return snapshots;
        }
        for (ProductSkuSpec relation : productSkuMapper.findSkuSpecsBySkuIds(skuIds)) {
            snapshots.computeIfAbsent(relation.getSkuId(), key -> new LinkedHashMap<>())
                    .put(relation.getSpecName(), relation.getSpecValue());
        }
        return snapshots;
    }

    private String buildSkuName(CartItemView cart) {
        String specText = cart.getSkuSpec() == null ? "" : cart.getSkuSpec().trim();
        String name = specText.isEmpty() ? cart.getProductName() : cart.getProductName() + " " + specText;
        if (name == null) {
            return null;
        }
        return name.length() > SKU_NAME_MAX_LENGTH ? name.substring(0, SKU_NAME_MAX_LENGTH) : name;
    }

    private String toJson(Map<String, String> snapshot) {
        if (snapshot == null || snapshot.isEmpty()) {
            return null;
        }
        try {
            return objectMapper.writeValueAsString(snapshot);
        } catch (JacksonException ex) {
            throw new IllegalStateException("SKU 规格快照序列化失败", ex);
        }
    }

    private OrderDetailView toDetail(Order order) {
        List<OrderItem> items = orderItemMapper.findByOrderId(order.getId());
        List<Long> itemIds = items.stream().map(OrderItem::getId)
                .filter(Objects::nonNull).distinct().collect(Collectors.toList());
        Map<Long, Integer> inflight = new HashMap<>();
        for (Map<String, Object> row : refundItemMapper.sumInflightQuantitiesByOrderId(order.getId())) {
            putQuantity(inflight, row);
        }
        Map<Long, BigDecimal> inflightAmounts = new HashMap<>();
        for (Map<String, Object> row : refundItemMapper.sumInflightAmountsByOrderId(order.getId())) {
            putAmount(inflightAmounts, row);
        }
        Map<Long, ProductReview> reviews = new HashMap<>();
        if (order.getUserId() != null && !itemIds.isEmpty()) {
            for (ProductReview review : productReviewMapper.findByOrderItemIdsAndUserId(
                    itemIds, order.getUserId())) {
                reviews.put(review.getOrderItemId(), review);
            }
        }
        Payment payment = order.getStatus() != null && order.getStatus() == OrderStatus.PENDING_PAYMENT
                ? paymentMapper.findReusableByOrderId(order.getId())
                : paymentMapper.findSuccessByOrderId(order.getId());
        return decorate(OrderDetailView.from(order, items), order, inflight, inflightAmounts,
                reviews, payment);
    }

    private List<OrderDetailView> toDetails(List<Order> orders) {
        if (orders == null || orders.isEmpty()) {
            return Collections.emptyList();
        }
        List<Long> orderIds = orders.stream().map(Order::getId).collect(Collectors.toList());
        List<OrderItem> allItems = orderItemMapper.findByOrderIds(orderIds);
        Map<Long, List<OrderItem>> itemsByOrder = allItems.stream()
                .collect(Collectors.groupingBy(OrderItem::getOrderId));
        List<Long> allItemIds = allItems.stream().map(OrderItem::getId)
                .filter(Objects::nonNull).distinct().collect(Collectors.toList());

        // 批量加载在途退款、评价与支付信息，避免订单列表逐单查询（N+1）
        Map<Long, Integer> inflight = new HashMap<>();
        Map<Long, BigDecimal> inflightAmounts = new HashMap<>();
        Map<Long, ProductReview> reviews = new HashMap<>();
        for (Map<String, Object> row : refundItemMapper.sumInflightQuantitiesByOrderIds(orderIds)) {
            putQuantity(inflight, row);
        }
        for (Map<String, Object> row : refundItemMapper.sumInflightAmountsByOrderIds(orderIds)) {
            putAmount(inflightAmounts, row);
        }
        if (!allItemIds.isEmpty()) {
            for (ProductReview review : productReviewMapper.findByOrderItemIds(allItemIds)) {
                reviews.put(review.getOrderItemId(), review);
            }
        }
        Set<Long> pendingOrderIds = orders.stream()
                .filter(order -> order.getStatus() != null
                        && order.getStatus() == OrderStatus.PENDING_PAYMENT)
                .map(Order::getId).collect(Collectors.toSet());
        Map<Long, Payment> reusablePayments = new HashMap<>();
        if (!pendingOrderIds.isEmpty()) {
            for (Payment payment : paymentMapper.findReusableByOrderIds(pendingOrderIds)) {
                reusablePayments.putIfAbsent(payment.getOrderId(), payment);
            }
        }
        Map<Long, Payment> successPayments = new HashMap<>();
        for (Payment payment : paymentMapper.findSuccessByOrderIds(orderIds)) {
            successPayments.putIfAbsent(payment.getOrderId(), payment);
        }

        return orders.stream().map(order -> {
            List<OrderItem> items = itemsByOrder.getOrDefault(order.getId(), Collections.emptyList());
            Payment payment = order.getStatus() != null
                    && order.getStatus() == OrderStatus.PENDING_PAYMENT
                    ? reusablePayments.get(order.getId()) : successPayments.get(order.getId());
            return decorate(OrderDetailView.from(order, items), order, inflight, inflightAmounts,
                    reviews, payment);
        }).collect(Collectors.toList());
    }

    private void putQuantity(Map<Long, Integer> target, Map<String, Object> row) {
        Object idValue = row.get("orderItemId");
        if (idValue == null) {
            return;
        }
        Object qtyValue = row.get("quantity");
        int quantity = qtyValue == null ? 0 : ((Number) qtyValue).intValue();
        target.put(((Number) idValue).longValue(), quantity);
    }

    private void putAmount(Map<Long, BigDecimal> target, Map<String, Object> row) {
        Object idValue = row.get("orderItemId");
        Object amountValue = row.get("amount");
        if (idValue != null && amountValue != null) {
            target.put(((Number) idValue).longValue(), new BigDecimal(amountValue.toString()));
        }
    }

    private OrderDetailView decorate(OrderDetailView view, Order order, Map<Long, Integer> inflight,
                                     Map<Long, BigDecimal> inflightAmounts,
                                     Map<Long, ProductReview> reviews, Payment payment) {
        if (view.getItems() != null) {
            for (OrderItemView item : view.getItems()) {
                int occupied = inflight.getOrDefault(item.getId(), 0);
                BigDecimal occupiedAmount = inflightAmounts.getOrDefault(item.getId(), BigDecimal.ZERO);
                item.setInflightQuantity(occupied);
                int availableQuantity = Math.max(item.getRefundableQuantity() - occupied, 0);
                item.setRefundableQuantity(availableQuantity);
                item.setRefundableAmount(item.getRefundableAmount().subtract(occupiedAmount)
                        .max(BigDecimal.ZERO));
            }
            for (OrderItemView item : view.getItems()) {
                ProductReview review = reviews.get(item.getId());
                item.setReviewed(review != null);
                item.setReviewId(review == null ? null : review.getId());
            }
        }
        Date expireTime = expireTimeOf(order);
        view.setExpireTime(expireTime);
        if (order.getStatus() != null && order.getStatus() == OrderStatus.PENDING_PAYMENT) {
            long remaining = (expireTime.getTime() - System.currentTimeMillis()) / 1000;
            view.setRemainingSeconds(Math.max(remaining, 0));
        } else {
            view.setRemainingSeconds(0);
        }
        view.setPayment(OrderPaymentView.from(payment));
        view.setRefundDeadline(completedDeadline(order));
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

    private OrderCreateView createView(Order order) {
        OrderCreateView view = new OrderCreateView(order.getId(), order.getOrderNo());
        Date expireTime = expireTimeOf(order);
        view.setExpireTime(expireTime);
        long remaining = (expireTime.getTime() - System.currentTimeMillis()) / 1000;
        view.setRemainingSeconds(Math.max(remaining, 0));
        return view;
    }

    private Date expireTimeOf(Order order) {
        Date createTime = order.getCreateTime() == null ? new Date() : order.getCreateTime();
        return new Date(createTime.getTime() + timeoutMinutes * 60_000L);
    }
}
