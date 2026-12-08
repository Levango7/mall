package com.example.ecommerce;

import com.example.ecommerce.common.BusinessException;
import com.example.ecommerce.dto.CreateOrderRequest;
import com.example.ecommerce.dto.OrderCreateView;
import com.example.ecommerce.dto.OrderStatus;
import com.example.ecommerce.dto.PaymentCreateRequest;
import com.example.ecommerce.dto.PaymentNotifyResult;
import com.example.ecommerce.dto.PaymentStatus;
import com.example.ecommerce.dto.PaymentView;
import com.example.ecommerce.entity.User;
import com.example.ecommerce.mapper.UserMapper;
import com.example.ecommerce.payment.MockPaymentGateway;
import com.example.ecommerce.payment.PaymentGateway;
import com.example.ecommerce.payment.PaymentNotification;
import com.example.ecommerce.payment.PaymentUrls;
import com.example.ecommerce.service.CartService;
import com.example.ecommerce.service.OrderService;
import com.example.ecommerce.service.OrderTimeoutService;
import com.example.ecommerce.service.PaymentService;
import com.example.ecommerce.service.UserService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import java.util.Collections;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
class OrderTimeoutIntegrationTest {
    @Autowired private OrderTimeoutService orderTimeoutService;
    @Autowired private OrderService orderService;
    @Autowired private CartService cartService;
    @Autowired private UserService userService;
    @Autowired private UserMapper userMapper;
    @Autowired private PaymentService paymentService;
    @Autowired private PaymentGateway paymentGateway;
    @Autowired private JdbcTemplate jdbcTemplate;

    @BeforeEach
    void setUp() {
        jdbcTemplate.execute("TRUNCATE TABLE payment_notify_log, payment, order_item, \"order\", cart, \"user\""
                + " RESTART IDENTITY CASCADE");
        jdbcTemplate.update("UPDATE product SET stock = 100, status = 1 WHERE id = 1");
    }

    @Test
    void expiredOrderIsClosedAndStockReleasedExactlyOnce() {
        User user = createUser("timeout-close");
        Long orderId = createOrder(user, "timeout-close-0000001");
        String paymentNo = createPayment(user, orderId, "timeout-close-pay-0001");
        assertThat(stockOf(1L)).isEqualTo(99);

        markOrderExpired(orderId);

        assertThat(orderTimeoutService.closeExpiredOrders(10)).isEqualTo(1);
        assertThat(orderStatus(orderId)).isEqualTo(OrderStatus.CANCELLED);
        assertThat(paymentStatus(paymentNo)).isEqualTo(PaymentStatus.CLOSED);
        assertThat(stockOf(1L)).isEqualTo(100);

        // 幂等：再次扫描不会重复释放库存
        assertThat(orderTimeoutService.closeExpiredOrders(10)).isZero();
        assertThat(stockOf(1L)).isEqualTo(100);
    }

    @Test
    void freshPendingOrderIsNotClosed() {
        User user = createUser("timeout-fresh");
        Long orderId = createOrder(user, "timeout-fresh-0000001");
        String paymentNo = createPayment(user, orderId, "timeout-fresh-pay-0001");

        assertThat(orderTimeoutService.closeExpiredOrders(10)).isZero();
        assertThat(orderStatus(orderId)).isEqualTo(OrderStatus.PENDING_PAYMENT);
        assertThat(stockOf(1L)).isEqualTo(99);

        // 支付单有效期不得晚于订单支付截止时间
        java.util.Date paymentExpire = jdbcTemplate.queryForObject(
                "SELECT expire_time FROM payment WHERE payment_no = ?", java.util.Date.class, paymentNo);
        java.util.Date orderDeadline = jdbcTemplate.queryForObject(
                "SELECT create_time + INTERVAL '30 minutes' FROM \"order\" WHERE id = ?",
                java.util.Date.class, orderId);
        assertThat(paymentExpire).isNotNull().isBeforeOrEqualTo(orderDeadline);
    }

    @Test
    void paidOrderIsNotClosedAfterDeadline() {
        User user = createUser("timeout-paid");
        Long orderId = createOrder(user, "timeout-paid-0000001");
        String paymentNo = createPayment(user, orderId, "timeout-paid-pay-0001");

        PaymentNotifyResult result = paymentService.handleNotification(
                PaymentNotification.form("MOCK", successNotify(paymentNo)));
        assertThat(result.getReply()).isEqualTo(PaymentNotifyResult.SUCCESS);
        assertThat(orderStatus(orderId)).isEqualTo(OrderStatus.PAID);

        markOrderExpired(orderId);

        assertThat(orderTimeoutService.closeExpiredOrders(10)).isZero();
        assertThat(orderStatus(orderId)).isEqualTo(OrderStatus.PAID);
        assertThat(paymentStatus(paymentNo)).isEqualTo(PaymentStatus.SUCCESS);
        assertThat(stockOf(1L)).isEqualTo(99);
    }

    @Test
    void expiredOrderRejectsNewPaymentAndIsClosedByScanner() {
        User user = createUser("timeout-reject");
        Long orderId = createOrder(user, "timeout-reject-000001");
        markOrderExpired(orderId);

        PaymentCreateRequest request = new PaymentCreateRequest();
        request.setOrderId(orderId);
        request.setIdempotencyKey("timeout-reject-pay-00001");
        assertThatThrownBy(() -> paymentService.create(user.getId(), request, urls()))
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).getCode())
                .isEqualTo("ORDER_EXPIRED");
        assertThat(count("SELECT COUNT(*) FROM payment")).isZero();

        assertThat(orderTimeoutService.closeExpiredOrders(10)).isEqualTo(1);
        assertThat(orderStatus(orderId)).isEqualTo(OrderStatus.CANCELLED);
        assertThat(stockOf(1L)).isEqualTo(100);
    }

    @Test
    void closeIfExpiredReleasesOnlyExpiredOrder() {
        User user = createUser("timeout-single");
        Long expiredOrderId = createOrder(user, "timeout-single-000001");
        Long freshOrderId = createOrder(user, "timeout-single-000002");
        markOrderExpired(expiredOrderId);

        assertThat(orderTimeoutService.closeIfExpired(freshOrderId)).isFalse();
        assertThat(orderTimeoutService.closeIfExpired(expiredOrderId)).isTrue();
        assertThat(orderStatus(expiredOrderId)).isEqualTo(OrderStatus.CANCELLED);
        assertThat(orderStatus(freshOrderId)).isEqualTo(OrderStatus.PENDING_PAYMENT);
        assertThat(stockOf(1L)).isEqualTo(99);
    }

    private java.util.Map<String, String> successNotify(String paymentNo) {
        return ((MockPaymentGateway) paymentGateway)
                .buildSuccessNotify(paymentNo, "MOCKTIMEOUT" + System.nanoTime(), "7999.00");
    }

    private PaymentUrls urls() {
        return new PaymentUrls("http://localhost/ecommerce/api/payment/notify",
                "http://localhost/ecommerce/api/payment/return", "/ecommerce",
                "http://localhost:8080", "127.0.0.1");
    }

    private String createPayment(User user, Long orderId, String key) {
        PaymentCreateRequest request = new PaymentCreateRequest();
        request.setOrderId(orderId);
        request.setIdempotencyKey(key);
        PaymentView view = paymentService.create(user.getId(), request, urls());
        return view.getPaymentNo();
    }

    private Long createOrder(User user, String key) {
        cartService.addToCart(user.getId(), 1L, 1);
        Long cartId = jdbcTemplate.queryForObject(
                "SELECT id FROM cart WHERE user_id = ? AND product_id = 1", Long.class, user.getId());
        CreateOrderRequest request = new CreateOrderRequest();
        request.setCartIds(Collections.singletonList(cartId));
        request.setRecipientName("Timeout User");
        request.setRecipientPhone("13800000000");
        request.setRecipientAddress("Timeout Address");
        request.setIdempotencyKey(key);
        OrderCreateView view = orderService.createFromCart(user.getId(), request);
        return view.getOrderId();
    }

    private User createUser(String username) {
        User user = new User();
        user.setUsername(username);
        user.setPassword("Secret123");
        user.setEmail(username + "@example.com");
        user.setPhone("13800000000");
        user.setAddress("Test Address");
        userService.register(user);
        return userMapper.findByUsername(username);
    }

    private void markOrderExpired(Long orderId) {
        jdbcTemplate.update("UPDATE \"order\" SET create_time = CURRENT_TIMESTAMP - INTERVAL '31 minutes'"
                + " WHERE id = ?", orderId);
    }

    private int orderStatus(Long orderId) {
        Integer value = jdbcTemplate.queryForObject(
                "SELECT status FROM \"order\" WHERE id = ?", Integer.class, orderId);
        return value == null ? -1 : value;
    }

    private int paymentStatus(String paymentNo) {
        Integer value = jdbcTemplate.queryForObject(
                "SELECT status FROM payment WHERE payment_no = ?", Integer.class, paymentNo);
        return value == null ? -1 : value;
    }

    private int stockOf(Long productId) {
        Integer value = jdbcTemplate.queryForObject(
                "SELECT stock FROM product WHERE id = ?", Integer.class, productId);
        return value == null ? -1 : value;
    }

    private int count(String sql) {
        Integer value = jdbcTemplate.queryForObject(sql, Integer.class);
        return value == null ? 0 : value;
    }
}
