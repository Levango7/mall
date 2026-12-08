package com.example.ecommerce;

import com.example.ecommerce.common.CurrentUser;
import com.example.ecommerce.dto.CreateOrderRequest;
import com.example.ecommerce.entity.User;
import com.example.ecommerce.mapper.UserMapper;
import com.example.ecommerce.service.UserService;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
class ECommerceIntegrationTest {
    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private JdbcTemplate jdbcTemplate;
    @Autowired private UserService userService;
    @Autowired private UserMapper userMapper;
    @Autowired private PasswordEncoder passwordEncoder;

    @BeforeEach
    void cleanDatabase() {
        jdbcTemplate.execute("TRUNCATE TABLE payment_notify_log, payment, order_item, \"order\", cart, \"user\""
                + " RESTART IDENTITY CASCADE");
        jdbcTemplate.update("DELETE FROM product WHERE id > 8");
        jdbcTemplate.update("UPDATE product SET stock = 100, status = 1 WHERE id = 1");
        jdbcTemplate.update("UPDATE product SET stock = 200, status = 1 WHERE id = 3");
    }

    @Test
    void protectedApisRejectAnonymousAndProductWritesRequireAdmin() throws Exception {
        mockMvc.perform(get("/api/cart/list"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"))
                .andExpect(jsonPath("$.data").doesNotExist());
        mockMvc.perform(get("/api/order/list")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/user/info")).andExpect(status().isUnauthorized());
        mockMvc.perform(post("/api/product/add").contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isUnauthorized());

        MockHttpSession userSession = sessionFor(createUser("buyer"));
        String product = "{\"name\":\"Unauthorized\",\"description\":\"test\",\"price\":1.00,"
                + "\"stock\":1,\"categoryId\":1,\"status\":1}";
        mockMvc.perform(post("/api/product/add").session(userSession)
                        .contentType(MediaType.APPLICATION_JSON).content(product))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));

        User admin = createUser("admin-user");
        admin.setRole(1);
        userMapper.update(admin);
        User storedAdmin = userMapper.findByUsername("admin-user");
        storedAdmin.setPassword(null);
        MockHttpSession adminSession = sessionFor(storedAdmin);
        mockMvc.perform(post("/api/product/add").session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON).content(product))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value("OK"));
    }

    @Test
    void passwordsAreHashedAndNeverReturned() throws Exception {
        Map<String, Object> request = new HashMap<>();
        request.put("username", "secure-user");
        request.put("password", "Secret123");
        request.put("email", "secure@example.com");
        request.put("phone", "13800000000");
        request.put("address", "Test Address");
        String body = objectMapper.writeValueAsString(request);

        String registerResponse = mockMvc.perform(post("/api/user/register")
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.id").isNumber())
                .andExpect(jsonPath("$.data.username").value("secure-user"))
                .andExpect(content().string(org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString("password"))))
                .andReturn().getResponse().getContentAsString();
        assertThat(registerResponse).doesNotContain("Secret123");

        long responseUserId = objectMapper.readTree(registerResponse).path("data").path("id").asLong();
        Long storedUserId = jdbcTemplate.queryForObject(
                "SELECT id FROM \"user\" WHERE username = 'secure-user'", Long.class);
        assertThat(responseUserId).isPositive().isEqualTo(storedUserId);

        String stored = jdbcTemplate.queryForObject(
                "SELECT password FROM \"user\" WHERE username = 'secure-user'", String.class);
        assertThat(stored).startsWith("$2");
        assertThat(passwordEncoder.matches("Secret123", stored)).isTrue();

        mockMvc.perform(post("/api/user/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"secure-user\",\"password\":\"Secret123\"}"))
                .andExpect(status().isOk())
                .andExpect(content().string(org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString("password"))));
        mockMvc.perform(post("/api/user/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"secure-user\",\"password\":\"wrong\"}"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(post("/api/user/register").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("USERNAME_EXISTS"));
    }

    @Test
    void cartItemsCannotBeModifiedByAnotherUserAndQuantityIsValidated() throws Exception {
        User owner = createUser("cart-owner");
        User other = createUser("cart-other");
        MockHttpSession ownerSession = sessionFor(owner);
        MockHttpSession otherSession = sessionFor(other);

        mockMvc.perform(post("/api/cart/add").session(ownerSession)
                        .param("productId", "1").param("quantity", "2"))
                .andExpect(status().isOk());
        Long cartId = jdbcTemplate.queryForObject(
                "SELECT id FROM cart WHERE user_id = ? AND product_id = 1", Long.class, owner.getId());

        mockMvc.perform(put("/api/cart/update/quantity").session(otherSession)
                        .param("cartId", String.valueOf(cartId)).param("quantity", "3"))
                .andExpect(status().isNotFound());
        mockMvc.perform(delete("/api/cart/delete/{id}", cartId).session(otherSession))
                .andExpect(status().isNotFound());
        mockMvc.perform(put("/api/cart/update/quantity").session(ownerSession)
                        .param("cartId", String.valueOf(cartId)).param("quantity", "0"))
                .andExpect(status().isBadRequest());
        Integer quantity = jdbcTemplate.queryForObject(
                "SELECT quantity FROM cart WHERE id = ?", Integer.class, cartId);
        assertThat(quantity).isEqualTo(2);
    }

    @Test
    void checkoutAndOrderUseDatabasePricesAndSupportIdempotencyAndOwnership() throws Exception {
        User buyer = createUser("order-buyer");
        User other = createUser("order-other");
        MockHttpSession session = sessionFor(buyer);

        addToCart(session, 1L, 1);
        addToCart(session, 3L, 2);
        Long cart1 = cartId(buyer.getId(), 1L);
        Long cart3 = cartId(buyer.getId(), 3L);

        mockMvc.perform(get("/api/cart/checkout").session(session)
                        .param("cartIds", cart1 + "," + cart3))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalAmount").value(11797.00))
                .andExpect(jsonPath("$.data.allAvailable").value(true))
                .andExpect(jsonPath("$.data.items.length()").value(2));

        Map<String, Object> payload = orderPayload(Arrays.asList(cart1, cart3), "idem-order-0001-0000");
        payload.put("totalAmount", 0.01);
        Map<String, Object> fakeItem = new HashMap<>();
        fakeItem.put("productId", 1);
        fakeItem.put("price", 0.01);
        payload.put("orderItems", Collections.singletonList(fakeItem));
        String orderBody = objectMapper.writeValueAsString(payload);

        String response = mockMvc.perform(post("/api/order/create").session(session)
                        .contentType(MediaType.APPLICATION_JSON).content(orderBody))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.orderId").isNumber())
                .andExpect(jsonPath("$.data.orderNo").isString())
                .andReturn().getResponse().getContentAsString();
        Long orderId = objectMapper.readTree(response).path("data").path("orderId").asLong();

        BigDecimal total = jdbcTemplate.queryForObject(
                "SELECT total_amount FROM \"order\" WHERE id = ?", BigDecimal.class, orderId);
        assertThat(total).isEqualByComparingTo("11797.00");
        Integer itemCount = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM order_item WHERE order_id = ?", Integer.class, orderId);
        assertThat(itemCount).isEqualTo(2);
        Integer cartCount = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM cart WHERE user_id = ?", Integer.class, buyer.getId());
        assertThat(cartCount).isZero();
        assertThat(jdbcTemplate.queryForObject("SELECT stock FROM product WHERE id = 1", Integer.class))
                .isEqualTo(99);
        assertThat(jdbcTemplate.queryForObject("SELECT stock FROM product WHERE id = 3", Integer.class))
                .isEqualTo(198);

        mockMvc.perform(get("/api/order/detail/{id}", orderId).session(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalAmount").value(11797.00))
                .andExpect(jsonPath("$.data.items.length()").value(2))
                .andExpect(jsonPath("$.data.statusText").value("待支付"));
        mockMvc.perform(get("/api/order/detail/{id}", orderId).session(sessionFor(other)))
                .andExpect(status().isNotFound());

        String repeatResponse = mockMvc.perform(post("/api/order/create").session(session)
                        .contentType(MediaType.APPLICATION_JSON).content(orderBody))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        Long repeatedId = objectMapper.readTree(repeatResponse).path("data").path("orderId").asLong();
        assertThat(repeatedId).isEqualTo(orderId);
        assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM \"order\"", Integer.class)).isEqualTo(1);

        MockHttpSession otherSession = sessionFor(other);
        addToCart(otherSession, 1L, 1);
        Long otherCartId = cartId(other.getId(), 1L);
        String otherResponse = mockMvc.perform(post("/api/order/create").session(otherSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(orderPayload(
                                Collections.singletonList(otherCartId), "idem-order-0001-0000"))))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        Long otherOrderId = objectMapper.readTree(otherResponse).path("data").path("orderId").asLong();
        assertThat(otherOrderId).isNotEqualTo(orderId);
        assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM \"order\"", Integer.class)).isEqualTo(2);
    }

    @Test
    void unavailableOrInsufficientStockCreatesNoOrderAndKeepsCart() throws Exception {
        User buyer = createUser("stock-buyer");
        MockHttpSession session = sessionFor(buyer);
        addToCart(session, 1L, 2);
        Long cartId = cartId(buyer.getId(), 1L);
        jdbcTemplate.update("UPDATE product SET stock = 1 WHERE id = 1");

        mockMvc.perform(post("/api/order/create").session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(orderPayload(
                                Collections.singletonList(cartId), "idem-stock-0001-0000"))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CART_ITEM_UNAVAILABLE"));
        assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM \"order\"", Integer.class)).isZero();
        assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM order_item", Integer.class)).isZero();
        assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM cart WHERE id = ?",
                Integer.class, cartId)).isEqualTo(1);
    }

    @Test
    void statusMachineAndCancelRestockAreEnforced() throws Exception {
        User buyer = createUser("status-buyer");
        MockHttpSession userSession = sessionFor(buyer);
        User admin = createUser("status-admin");
        admin.setRole(1);
        userMapper.update(admin);
        User storedAdmin = userMapper.findByUsername("status-admin");
        storedAdmin.setPassword(null);
        MockHttpSession adminSession = sessionFor(storedAdmin);

        Long paidOrder = createOneOrder(userSession, buyer.getId(), "idem-status-paid-0000");

        // 买家不能再通过状态接口直接推进支付
        mockMvc.perform(put("/api/order/{id}/status", paidOrder).session(userSession).param("action", "PAY"))
                .andExpect(status().isBadRequest());

        // 支付只能由支付回调驱动
        String paymentNo = createPayment(userSession, paidOrder, "idem-pay-status-000001");
        mockMvc.perform(post("/api/payment/mock/confirm").session(userSession).param("paymentNo", paymentNo))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/order/detail/{id}", paidOrder).session(userSession))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value(1));

        // 已支付订单不能再次发起支付
        mockMvc.perform(post("/api/payment/create").session(userSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(paymentPayload(paidOrder, "idem-pay-status-000002")))
                .andExpect(status().isConflict());

        mockMvc.perform(put("/api/order/{id}/status", paidOrder).session(userSession).param("action", "SHIP"))
                .andExpect(status().isForbidden());
        mockMvc.perform(put("/api/order/{id}/status", paidOrder).session(adminSession)
                        .param("action", "SHIP")
                        .param("shippingCompany", "顺丰速运")
                        .param("shippingNo", "SF1234567890"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value(2))
                .andExpect(jsonPath("$.data.shippingCompany").value("顺丰速运"))
                .andExpect(jsonPath("$.data.shippingNo").value("SF1234567890"));
        mockMvc.perform(put("/api/order/{id}/status", paidOrder).session(userSession).param("action", "CONFIRM"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value(3));
        mockMvc.perform(put("/api/order/{id}/status", paidOrder).session(userSession).param("action", "CANCEL"))
                .andExpect(status().isConflict());

        Long cancelledOrder = createOneOrder(userSession, buyer.getId(), "idem-status-cancel-000");
        Integer before = jdbcTemplate.queryForObject("SELECT stock FROM product WHERE id = 1", Integer.class);
        mockMvc.perform(put("/api/order/{id}/status", cancelledOrder).session(userSession).param("action", "CANCEL"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value(4));
        Integer after = jdbcTemplate.queryForObject("SELECT stock FROM product WHERE id = 1", Integer.class);
        assertThat(after).isEqualTo(before + 1);
        mockMvc.perform(put("/api/order/{id}/status", cancelledOrder).session(userSession).param("action", "CANCEL"))
                .andExpect(status().isConflict());
        assertThat(jdbcTemplate.queryForObject("SELECT stock FROM product WHERE id = 1", Integer.class))
                .isEqualTo(after);

        Long normalizedCancelOrder = createOneOrder(userSession, buyer.getId(), "idem-status-space-cancel");
        Integer beforeNormalized = jdbcTemplate.queryForObject(
                "SELECT stock FROM product WHERE id = 1", Integer.class);
        mockMvc.perform(put("/api/order/{id}/status", normalizedCancelOrder).session(userSession)
                        .param("action", " CaNcEl "))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value(4));
        Integer afterNormalized = jdbcTemplate.queryForObject(
                "SELECT stock FROM product WHERE id = 1", Integer.class);
        assertThat(afterNormalized).isEqualTo(beforeNormalized + 1);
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

    private MockHttpSession sessionFor(User user) {
        MockHttpSession session = new MockHttpSession();
        session.setAttribute(CurrentUser.SESSION_KEY, user);
        return session;
    }

    private void addToCart(MockHttpSession session, Long productId, int quantity) throws Exception {
        mockMvc.perform(post("/api/cart/add").session(session)
                        .param("productId", String.valueOf(productId))
                        .param("quantity", String.valueOf(quantity)))
                .andExpect(status().isOk());
    }

    private Long cartId(Long userId, Long productId) {
        return jdbcTemplate.queryForObject(
                "SELECT id FROM cart WHERE user_id = ? AND product_id = ?", Long.class, userId, productId);
    }

    private Long createOneOrder(MockHttpSession session, Long userId, String key) throws Exception {
        addToCart(session, 1L, 1);
        Long cartId = cartId(userId, 1L);
        String response = mockMvc.perform(post("/api/order/create").session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(orderPayload(
                                Collections.singletonList(cartId), key))))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(response).path("data").path("orderId").asLong();
    }

    private String createPayment(MockHttpSession session, Long orderId, String key) throws Exception {
        String response = mockMvc.perform(post("/api/payment/create").session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(paymentPayload(orderId, key)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.paymentNo").isString())
                .andExpect(jsonPath("$.data.payUrl").isString())
                .andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(response).path("data").path("paymentNo").asText();
    }

    private String paymentPayload(Long orderId, String key) {
        return "{\"orderId\":" + orderId + ",\"idempotencyKey\":\"" + key + "\"}";
    }

    private Map<String, Object> orderPayload(java.util.List<Long> cartIds, String key) {        Map<String, Object> payload = new HashMap<>();
        payload.put("cartIds", cartIds);
        payload.put("recipientName", "Test User");
        payload.put("recipientPhone", "13800000000");
        payload.put("recipientAddress", "Test Address");
        payload.put("idempotencyKey", key);
        return payload;
    }
}
