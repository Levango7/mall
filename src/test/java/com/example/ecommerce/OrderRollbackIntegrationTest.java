package com.example.ecommerce;

import com.example.ecommerce.dto.CreateOrderRequest;
import com.example.ecommerce.entity.User;
import com.example.ecommerce.mapper.OrderItemMapper;
import com.example.ecommerce.mapper.UserMapper;
import com.example.ecommerce.service.CartService;
import com.example.ecommerce.service.OrderService;
import com.example.ecommerce.service.UserService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.jdbc.core.JdbcTemplate;

import java.util.Collections;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;

@SpringBootTest
class OrderRollbackIntegrationTest {
    @Autowired private OrderService orderService;
    @Autowired private CartService cartService;
    @Autowired private UserService userService;
    @Autowired private UserMapper userMapper;
    @Autowired private JdbcTemplate jdbcTemplate;

    @MockitoBean private OrderItemMapper orderItemMapper;

    @BeforeEach
    void setUp() {
        jdbcTemplate.execute("TRUNCATE TABLE payment_notify_log, payment, order_item, \"order\", cart, \"user\""
                + " RESTART IDENTITY CASCADE");
        jdbcTemplate.update("UPDATE product SET stock = 100, status = 1 WHERE id = 1");
    }

    @Test
    void failureWhileWritingOrderItemsRollsBackOrderStockAndCart() {
        User user = createUser("rollback-user");
        cartService.addToCart(user.getId(), 1L, 2);
        Long cartId = jdbcTemplate.queryForObject(
                "SELECT id FROM cart WHERE user_id = ?", Long.class, user.getId());
        int stockBefore = jdbcTemplate.queryForObject(
                "SELECT stock FROM product WHERE id = 1", Integer.class);

        doThrow(new IllegalStateException("simulated item insert failure"))
                .when(orderItemMapper).insert(any());

        try {
            orderService.createFromCart(user.getId(), request(cartId));
        } catch (IllegalStateException expected) {
            // expected
        }

        assertThat(count("SELECT COUNT(*) FROM \"order\"")).isZero();
        assertThat(count("SELECT COUNT(*) FROM order_item")).isZero();
        assertThat(count("SELECT COUNT(*) FROM cart WHERE id = " + cartId)).isEqualTo(1);
        assertThat(jdbcTemplate.queryForObject("SELECT stock FROM product WHERE id = 1", Integer.class))
                .isEqualTo(stockBefore);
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

    private CreateOrderRequest request(Long cartId) {
        CreateOrderRequest request = new CreateOrderRequest();
        request.setCartIds(Collections.singletonList(cartId));
        request.setRecipientName("Test User");
        request.setRecipientPhone("13800000000");
        request.setRecipientAddress("Test Address");
        request.setIdempotencyKey("rollback-idem-0001");
        return request;
    }

    private int count(String sql) {
        Integer value = jdbcTemplate.queryForObject(sql, Integer.class);
        return value == null ? 0 : value;
    }
}
