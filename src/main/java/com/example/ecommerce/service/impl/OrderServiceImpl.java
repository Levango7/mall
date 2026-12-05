package com.example.ecommerce.service.impl;

import com.example.ecommerce.common.BusinessException;
import com.example.ecommerce.dto.CartItemView;
import com.example.ecommerce.dto.CreateOrderRequest;
import com.example.ecommerce.dto.OrderCreateView;
import com.example.ecommerce.dto.OrderDetailView;
import com.example.ecommerce.dto.OrderStatus;
import com.example.ecommerce.entity.Order;
import com.example.ecommerce.entity.OrderItem;
import com.example.ecommerce.mapper.OrderItemMapper;
import com.example.ecommerce.mapper.OrderMapper;
import com.example.ecommerce.mapper.PaymentMapper;
import com.example.ecommerce.mapper.ProductMapper;
import com.example.ecommerce.mapper.RefundMapper;
import com.example.ecommerce.service.CartService;
import com.example.ecommerce.service.OrderService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
public class OrderServiceImpl implements OrderService {
    private static final Logger log = LoggerFactory.getLogger(OrderServiceImpl.class);

    private final OrderMapper orderMapper;
    private final OrderItemMapper orderItemMapper;
    private final ProductMapper productMapper;
    private final PaymentMapper paymentMapper;
    private final RefundMapper refundMapper;
    private final CartService cartService;
    private final TransactionTemplate transactionTemplate;

    public OrderServiceImpl(OrderMapper orderMapper, OrderItemMapper orderItemMapper,
                            ProductMapper productMapper, PaymentMapper paymentMapper,
                            RefundMapper refundMapper,
                            CartService cartService,
                            PlatformTransactionManager transactionManager) {
        this.orderMapper = orderMapper;
        this.orderItemMapper = orderItemMapper;
        this.productMapper = productMapper;
        this.paymentMapper = paymentMapper;
        this.refundMapper = refundMapper;
        this.cartService = cartService;
        this.transactionTemplate = new TransactionTemplate(transactionManager);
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
        if (orders.isEmpty()) {
            return Collections.emptyList();
        }
        List<Long> orderIds = orders.stream().map(Order::getId).collect(Collectors.toList());
        List<OrderItem> allItems = orderItemMapper.findByOrderIds(orderIds);
        return orders.stream().map(order -> {
            List<OrderItem> items = allItems.stream()
                    .filter(item -> order.getId().equals(item.getOrderId()))
                    .collect(Collectors.toList());
            return OrderDetailView.from(order, items);
        }).collect(Collectors.toList());
    }

    @Override
    public OrderCreateView createFromCart(Long userId, CreateOrderRequest request) {
        Order existing = orderMapper.findByIdempotencyKey(userId, request.getIdempotencyKey());
        if (existing != null) {
            return new OrderCreateView(existing.getId(), existing.getOrderNo());
        }
        try {
            OrderCreateView created = transactionTemplate.execute(
                    status -> doCreateFromCart(userId, request));
            if (created == null) {
                throw new IllegalStateException("订单事务未返回结果");
            }
            return created;
        } catch (RuntimeException ex) {
            Order concurrent = orderMapper.findByIdempotencyKey(userId, request.getIdempotencyKey());
            if (concurrent != null) {
                log.info("Idempotent order recovered after concurrent conflict: orderId={}, userId={}",
                        concurrent.getId(), userId);
                return new OrderCreateView(concurrent.getId(), concurrent.getOrderNo());
            }
            throw ex;
        }
    }

    private OrderCreateView doCreateFromCart(Long userId, CreateOrderRequest request) {
        Order existing = orderMapper.findByIdempotencyKey(userId, request.getIdempotencyKey());
        if (existing != null) {
            return new OrderCreateView(existing.getId(), existing.getOrderNo());
        }

        List<CartItemView> carts = cartService.getCheckoutItems(userId, request.getCartIds());
        BigDecimal total = BigDecimal.ZERO;
        List<OrderItem> orderItems = new ArrayList<>();
        for (CartItemView cart : carts) {
            if (!cart.isAvailable()) {
                throw BusinessException.conflict("CART_ITEM_UNAVAILABLE",
                        (cart.getProductName() == null ? "所选商品" : cart.getProductName())
                                + "：" + cart.getUnavailableReason());
            }
            if (productMapper.decreaseStock(cart.getProductId(), cart.getQuantity()) != 1) {
                throw BusinessException.conflict("INSUFFICIENT_STOCK",
                        (cart.getProductName() == null ? "商品" : cart.getProductName()) + "库存不足");
            }
            OrderItem item = new OrderItem();
            item.setProductId(cart.getProductId());
            item.setProductName(cart.getProductName());
            item.setPrice(cart.getPrice());
            item.setQuantity(cart.getQuantity());
            orderItems.add(item);
            total = total.add(cart.getPrice().multiply(BigDecimal.valueOf(cart.getQuantity())));
        }

        Order order = new Order();
        order.setUserId(userId);
        order.setTotalAmount(total);
        order.setRecipientName(request.getRecipientName().trim());
        order.setRecipientPhone(request.getRecipientPhone().trim());
        order.setRecipientAddress(request.getRecipientAddress().trim());
        order.setStatus(OrderStatus.PENDING_PAYMENT);
        order.setIdempotencyKey(request.getIdempotencyKey());
        order.setOrderNo("ORD" + System.currentTimeMillis()
                + UUID.randomUUID().toString().replace("-", "").substring(0, 8).toUpperCase());
        orderMapper.insert(order);

        for (OrderItem item : orderItems) {
            item.setOrderId(order.getId());
            orderItemMapper.insert(item);
        }
        cartService.deletePurchasedItems(userId, request.getCartIds());
        log.info("Order created: orderId={}, userId={}, itemCount={}", order.getId(), userId, orderItems.size());
        return new OrderCreateView(order.getId(), order.getOrderNo());
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public OrderDetailView changeStatus(Long userId, boolean admin, Long orderId, String action) {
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
        if (orderMapper.updateStatusIfCurrent(orderId, current, target) != 1) {
            throw BusinessException.conflict("ORDER_STATUS_CHANGED", "订单状态已变化，请刷新后重试");
        }
        if ("CANCEL".equals(transition.getAction())) {
            List<OrderItem> items = orderItemMapper.findByOrderId(orderId);
            for (OrderItem item : items) {
                productMapper.increaseStock(item.getProductId(), item.getQuantity());
            }
            // 关闭该订单尚未完成的支付单，降低"取消后仍收到支付成功回调"的概率
            paymentMapper.closePendingByOrderId(orderId);
        }
        Order updated = orderMapper.findById(orderId);
        return toDetail(updated);
    }

    private OrderDetailView toDetail(Order order) {
        return OrderDetailView.from(order, orderItemMapper.findByOrderId(order.getId()));
    }
}
