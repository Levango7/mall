package com.example.ecommerce;

import com.example.ecommerce.dto.CreateOrderRequest;
import com.example.ecommerce.dto.OrderCreateView;
import com.example.ecommerce.entity.User;
import com.example.ecommerce.mapper.UserMapper;
import com.example.ecommerce.service.CartService;
import com.example.ecommerce.service.OrderService;
import com.example.ecommerce.service.UserService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import java.util.Collections;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
class OrderTransactionIntegrationTest {
    @Autowired private OrderService orderService;
    @Autowired private CartService cartService;
    @Autowired private UserService userService;
    @Autowired private UserMapper userMapper;
    @Autowired private JdbcTemplate jdbcTemplate;

    @BeforeEach
    void setUp() {
        jdbcTemplate.execute("TRUNCATE TABLE payment_notify_log, payment, order_item, \"order\", cart, \"user\""
                + " RESTART IDENTITY CASCADE");
        jdbcTemplate.update("UPDATE product SET stock = 100, status = 1 WHERE id = 1");
        jdbcTemplate.update("UPDATE product SET stock = 100, status = 1 WHERE id = 3");
    }

    @Test
    void concurrentStockDecreasesNeverMakeStockNegative() throws Exception {
        jdbcTemplate.update("UPDATE product SET stock = 5 WHERE id = 1");
        User user = createUser("concurrent-user");
        int threads = 10;
        ExecutorService executor = Executors.newFixedThreadPool(threads);
        CountDownLatch ready = new CountDownLatch(threads);
        CountDownLatch start = new CountDownLatch(1);
        CountDownLatch done = new CountDownLatch(threads);
        for (int i = 0; i < threads; i++) {
            executor.submit(() -> {
                ready.countDown();
                try {
                    start.await();
                    jdbcTemplate.update(
                            "UPDATE product SET stock = stock - 1 WHERE id = 1 AND stock >= 1 AND status = 1");
                } catch (InterruptedException ignored) {
                    Thread.currentThread().interrupt();
                } finally {
                    done.countDown();
                }
            });
        }
        ready.await(5, TimeUnit.SECONDS);
        start.countDown();
        assertThat(done.await(10, TimeUnit.SECONDS)).isTrue();
        executor.shutdownNow();
        Integer stock = jdbcTemplate.queryForObject("SELECT stock FROM product WHERE id = 1", Integer.class);
        assertThat(stock).isZero();
    }

    @Test
    void concurrentRequestsWithSameIdempotencyKeyReturnOneOrder() throws Exception {
        User user = createUser("concurrent-idem-user");
        cartService.addToCart(user.getId(), 1L, 1);
        Long cartId = jdbcTemplate.queryForObject(
                "SELECT id FROM cart WHERE user_id = ?", Long.class, user.getId());
        int stockBefore = jdbcTemplate.queryForObject(
                "SELECT stock FROM product WHERE id = 1", Integer.class);
        CreateOrderRequest request = request(cartId, "concurrent-idem-0001");

        int threads = 2;
        ExecutorService executor = Executors.newFixedThreadPool(threads);
        CountDownLatch ready = new CountDownLatch(threads);
        CountDownLatch start = new CountDownLatch(1);
        CountDownLatch done = new CountDownLatch(threads);
        java.util.List<OrderCreateView> results = java.util.Collections.synchronizedList(
                new java.util.ArrayList<>());
        java.util.List<Throwable> errors = java.util.Collections.synchronizedList(
                new java.util.ArrayList<>());
        for (int i = 0; i < threads; i++) {
            executor.submit(() -> {
                ready.countDown();
                try {
                    start.await();
                    results.add(orderService.createFromCart(user.getId(), request));
                } catch (Throwable ex) {
                    errors.add(ex);
                } finally {
                    done.countDown();
                }
            });
        }
        ready.await(5, TimeUnit.SECONDS);
        start.countDown();
        assertThat(done.await(15, TimeUnit.SECONDS)).isTrue();
        executor.shutdownNow();

        assertThat(errors).isEmpty();
        assertThat(results).hasSize(2);
        assertThat(results.get(0).getOrderId()).isEqualTo(results.get(1).getOrderId());
        assertThat(count("SELECT COUNT(*) FROM \"order\"")).isEqualTo(1);
        assertThat(count("SELECT COUNT(*) FROM order_item")).isEqualTo(1);
        assertThat(count("SELECT COUNT(*) FROM cart")).isZero();
        assertThat(jdbcTemplate.queryForObject("SELECT stock FROM product WHERE id = 1", Integer.class))
                .isEqualTo(stockBefore - 1);
    }

    private User createUser(String username) {
        User user = new User();
        user.setUsername(username);
        user.setPassword("Secret123");
        user.setEmail(username + "@example.com");
        user.setPhone("13800000000");
        user.setAddress("Test");
        userService.register(user);
        return userMapper.findByUsername(username);
    }

    private CreateOrderRequest request(Long cartId, String key) {
        CreateOrderRequest request = new CreateOrderRequest();
        request.setCartIds(Collections.singletonList(cartId));
        request.setRecipientName("Test User");
        request.setRecipientPhone("13800000000");
        request.setRecipientAddress("Test Address");
        request.setIdempotencyKey(key);
        return request;
    }

    private int count(String sql) {
        Integer value = jdbcTemplate.queryForObject(sql, Integer.class);
        return value == null ? 0 : value;
    }
}
