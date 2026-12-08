package com.example.ecommerce;

import com.example.ecommerce.common.CurrentUser;
import com.example.ecommerce.entity.User;
import com.example.ecommerce.mapper.UserMapper;
import com.example.ecommerce.payment.MockPaymentGateway;
import com.example.ecommerce.payment.PaymentGateway;
import com.example.ecommerce.service.UserService;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;

import java.math.BigDecimal;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class OrderModuleIntegrationTest {
    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private JdbcTemplate jdbcTemplate;
    @Autowired private UserService userService;
    @Autowired private UserMapper userMapper;
    @Autowired private PaymentGateway paymentGateway;

    @BeforeEach
    void setUp() {
        jdbcTemplate.execute("TRUNCATE TABLE coupon_event_log, user_coupon, coupon_scope, coupon_template,"
                + " product_sku_spec, product_sku, product_spec_value, product_spec,"
                + " payment_notify_log, payment, refund, order_item, \"order\", cart, \"user\""
                + " RESTART IDENTITY CASCADE");
        jdbcTemplate.update("DELETE FROM product WHERE id > 8");
        jdbcTemplate.update("UPDATE product SET stock = 100, status = 1, has_sku = FALSE WHERE id = 1");
    }

    @Test
    void orderPageSupportsPaginationAndStatusFilter() throws Exception {
        mockMvc.perform(get("/api/order/page")).andExpect(status().isUnauthorized());

        User first = createUser("order-page-first");
        User second = createUser("order-page-second");
        insertOrder(first.getId(), 0, "page-first-pending-01");
        insertOrder(first.getId(), 1, "page-first-paid-0001");
        insertOrder(first.getId(), 3, "page-first-done-0001");
        insertOrder(second.getId(), 1, "page-second-paid-001");

        MockHttpSession firstSession = sessionFor(first);
        mockMvc.perform(get("/api/order/page").session(firstSession)
                        .param("page", "1").param("size", "2"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.page").value(1))
                .andExpect(jsonPath("$.data.size").value(2))
                .andExpect(jsonPath("$.data.total").value(3))
                .andExpect(jsonPath("$.data.totalPages").value(2))
                .andExpect(jsonPath("$.data.items.length()").value(2));
        mockMvc.perform(get("/api/order/page").session(firstSession)
                        .param("page", "2").param("size", "2"))
                .andExpect(jsonPath("$.data.items.length()").value(1))
                .andExpect(jsonPath("$.data.total").value(3));
        mockMvc.perform(get("/api/order/page").session(firstSession).param("status", "1"))
                .andExpect(jsonPath("$.data.total").value(1))
                .andExpect(jsonPath("$.data.items[0].status").value(1));

        User admin = createAdmin("order-page-admin");
        MockHttpSession adminSession = sessionFor(admin);
        mockMvc.perform(get("/api/order/page").session(adminSession))
                .andExpect(jsonPath("$.data.total").value(4));
        mockMvc.perform(get("/api/order/page").session(adminSession)
                        .param("userId", String.valueOf(first.getId())))
                .andExpect(jsonPath("$.data.total").value(3));
        mockMvc.perform(get("/api/order/page").session(adminSession).param("status", "3"))
                .andExpect(jsonPath("$.data.total").value(1));
    }

    @Test
    void addressUpdateOnlyForPendingOrders() throws Exception {
        User owner = createUser("order-address-owner");
        User other = createUser("order-address-other");
        Long orderId = insertOrder(owner.getId(), 0, "addr-pending-key-01");
        MockHttpSession ownerSession = sessionFor(owner);

        mockMvc.perform(put("/api/order/{id}/address", orderId).session(ownerSession)
                        .contentType("application/json")
                        .content("{\"recipientName\":\"新收货人\",\"recipientPhone\":\"13900000000\","
                                + "\"recipientAddress\":\"新收货地址\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.recipientName").value("新收货人"));
        assertThat(jdbcTemplate.queryForObject(
                "SELECT recipient_address FROM \"order\" WHERE id = ?", String.class, orderId))
                .isEqualTo("新收货地址");

        mockMvc.perform(put("/api/order/{id}/address", orderId).session(sessionFor(other))
                        .contentType("application/json")
                        .content("{\"recipientName\":\"越权\",\"recipientPhone\":\"13900000000\","
                                + "\"recipientAddress\":\"越权地址\"}"))
                .andExpect(status().isNotFound());
        mockMvc.perform(put("/api/order/{id}/address", orderId).session(ownerSession)
                        .contentType("application/json")
                        .content("{\"recipientName\":\"\",\"recipientPhone\":\"13900000000\","
                                + "\"recipientAddress\":\"地址\"}"))
                .andExpect(status().isBadRequest());

        jdbcTemplate.update("UPDATE \"order\" SET status = 1 WHERE id = ?", orderId);
        mockMvc.perform(put("/api/order/{id}/address", orderId).session(ownerSession)
                        .contentType("application/json")
                        .content("{\"recipientName\":\"已支付\",\"recipientPhone\":\"13900000000\","
                                + "\"recipientAddress\":\"已支付地址\"}"))
                .andExpect(status().isConflict());
    }

    @Test
    void rebuyAddsOrderItemsToCart() throws Exception {
        User buyer = createUser("order-rebuy-buyer");
        Long orderId = insertOrder(buyer.getId(), 3, "rebuy-order-key-01");
        insertOrderItem(orderId, 2);
        MockHttpSession session = sessionFor(buyer);

        mockMvc.perform(post("/api/order/{id}/rebuy", orderId).session(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data").value(1));
        assertThat(jdbcTemplate.queryForObject(
                "SELECT quantity FROM cart WHERE user_id = ? AND product_id = 1", Integer.class,
                buyer.getId())).isEqualTo(2);

        mockMvc.perform(post("/api/order/{id}/rebuy", orderId).session(session))
                .andExpect(status().isOk());
        assertThat(jdbcTemplate.queryForObject(
                "SELECT quantity FROM cart WHERE user_id = ? AND product_id = 1", Integer.class,
                buyer.getId())).isEqualTo(4);

        jdbcTemplate.update("UPDATE product SET status = 0 WHERE id = 1");
        mockMvc.perform(post("/api/order/{id}/rebuy", orderId).session(session))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("REBUY_UNAVAILABLE"));
    }

    @Test
    void softDeleteTerminalOrders() throws Exception {
        User owner = createUser("order-delete-owner");
        User other = createUser("order-delete-other");
        MockHttpSession ownerSession = sessionFor(owner);
        Long cancelled = insertOrder(owner.getId(), 4, "delete-cancel-key-01");
        Long paid = insertOrder(owner.getId(), 1, "delete-paid-key-001");

        mockMvc.perform(delete("/api/order/{id}", cancelled).session(sessionFor(other)))
                .andExpect(status().isNotFound());
        mockMvc.perform(delete("/api/order/{id}", paid).session(ownerSession))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ORDER_STATUS_NOT_ALLOW_DELETE"));

        mockMvc.perform(delete("/api/order/{id}", cancelled).session(ownerSession))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/order/detail/{id}", cancelled).session(ownerSession))
                .andExpect(status().isNotFound());
        mockMvc.perform(get("/api/order/page").session(ownerSession))
                .andExpect(jsonPath("$.data.total").value(1))
                .andExpect(jsonPath("$.data.items[0].id").value(paid.intValue()));
    }

    @Test
    void createAndDetailReturnPaymentCountdownAndPaymentInfo() throws Exception {
        User buyer = createUser("order-countdown-buyer");
        MockHttpSession session = sessionFor(buyer);
        mockMvc.perform(post("/api/cart/add").session(session)
                        .param("productId", "1").param("quantity", "1"))
                .andExpect(status().isOk());
        Long cartId = jdbcTemplate.queryForObject(
                "SELECT id FROM cart WHERE user_id = ?", Long.class, buyer.getId());

        Map<String, Object> request = new HashMap<>();
        request.put("cartIds", java.util.Collections.singletonList(cartId));
        request.put("recipientName", "Test User");
        request.put("recipientPhone", "13800000000");
        request.put("recipientAddress", "Test Address");
        request.put("idempotencyKey", "countdown-order-key-01");
        String createJson = mockMvc.perform(post("/api/order/create").session(session)
                        .contentType("application/json")
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.expireTime").isNotEmpty())
                .andExpect(jsonPath("$.data.remainingSeconds").isNumber())
                .andReturn().getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8);
        long orderId = objectMapper.readTree(createJson).path("data").path("orderId").asLong();
        long remaining = objectMapper.readTree(createJson).path("data").path("remainingSeconds").asLong();
        assertThat(remaining).isBetween(1L, 1800L);

        mockMvc.perform(get("/api/order/detail/{id}", orderId).session(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.remainingSeconds").isNumber())
                .andExpect(jsonPath("$.data.expireTime").isNotEmpty());

        payOrder(session, orderId);

        mockMvc.perform(get("/api/order/detail/{id}", orderId).session(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value(1))
                .andExpect(jsonPath("$.data.remainingSeconds").value(0))
                .andExpect(jsonPath("$.data.payment.paymentNo").isNotEmpty())
                .andExpect(jsonPath("$.data.payment.status").value(1));
    }

    @Test
    void shippingRequiresLogisticsInfoAndConfirmCompletesOrder() throws Exception {
        User buyer = createUser("order-ship-buyer");
        User admin = createAdmin("order-ship-admin");
        Long orderId = insertOrder(buyer.getId(), 1, "ship-order-key-0001");
        MockHttpSession adminSession = sessionFor(admin);
        MockHttpSession buyerSession = sessionFor(buyer);

        mockMvc.perform(put("/api/order/{id}/status", orderId).session(adminSession)
                        .param("action", "SHIP"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_ARGUMENT"));

        mockMvc.perform(put("/api/order/{id}/status", orderId).session(adminSession)
                        .param("action", "SHIP")
                        .param("shippingCompany", "顺丰速运")
                        .param("shippingNo", "SF202612070001"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value(2))
                .andExpect(jsonPath("$.data.shippingCompany").value("顺丰速运"))
                .andExpect(jsonPath("$.data.shippingNo").value("SF202612070001"))
                .andExpect(jsonPath("$.data.shipTime").isNotEmpty());

        mockMvc.perform(put("/api/order/{id}/status", orderId).session(buyerSession)
                        .param("action", "CONFIRM"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value(3))
                .andExpect(jsonPath("$.data.completeTime").isNotEmpty());
    }

    private Long insertOrder(Long userId, int status, String idempotencyKey) {
        String orderNo = "ORD" + UUID.randomUUID().toString().replace("-", "").substring(0, 16);
        return jdbcTemplate.queryForObject("INSERT INTO \"order\" (order_no, user_id,"
                        + " total_amount, goods_amount, discount_amount, recipient_name,"
                        + " recipient_phone, recipient_address, status, idempotency_key,"
                        + " create_time, update_time) VALUES (?, ?, 7999.00, 7999.00, 0,"
                        + " 'Test User', '13800000000', 'Test Address', ?, ?,"
                        + " CURRENT_TIMESTAMP, CURRENT_TIMESTAMP) RETURNING id",
                Long.class, orderNo, userId, status, idempotencyKey);
    }

    private void insertOrderItem(Long orderId, int quantity) {
        jdbcTemplate.update("INSERT INTO order_item (order_id, product_id, product_name, price, quantity)"
                + " VALUES (?, 1, '测试商品', 7999.00, ?)", orderId, quantity);
    }

    private void payOrder(MockHttpSession session, long orderId) throws Exception {
        String paymentNo = createPayment(session, orderId, "countdown-pay-key-" + orderId);
        BigDecimal total = jdbcTemplate.queryForObject(
                "SELECT total_amount FROM \"order\" WHERE id = ?", BigDecimal.class, orderId);
        Map<String, String> notify = ((MockPaymentGateway) paymentGateway)
                .buildSuccessNotify(paymentNo, "MOCKCOUNTDOWN" + orderId, total.toPlainString());
        postNotify(notify).andExpect(status().isOk());
    }

    private String createPayment(MockHttpSession session, long orderId, String key) throws Exception {
        String response = mockMvc.perform(post("/api/payment/create").session(session)
                        .contentType("application/json")
                        .content("{\"orderId\":" + orderId + ",\"idempotencyKey\":\"" + key + "\"}"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8);
        return objectMapper.readTree(response).path("data").path("paymentNo").asText();
    }

    private ResultActions postNotify(Map<String, String> params) throws Exception {
        MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
        params.forEach(form::add);
        return mockMvc.perform(post("/api/payment/notify/mock")
                .contentType("application/x-www-form-urlencoded")
                .params(form));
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

    private User createAdmin(String username) {
        User user = createUser(username);
        jdbcTemplate.update("UPDATE \"user\" SET role = 1 WHERE id = ?", user.getId());
        return userMapper.findByUsername(username);
    }

    private MockHttpSession sessionFor(User user) {
        MockHttpSession session = new MockHttpSession();
        session.setAttribute(CurrentUser.SESSION_KEY, user);
        return session;
    }
}
