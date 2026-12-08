package com.example.ecommerce;

import com.example.ecommerce.common.CurrentUser;
import com.example.ecommerce.dto.OrderStatus;
import com.example.ecommerce.entity.User;
import com.example.ecommerce.mapper.UserMapper;
import com.example.ecommerce.payment.MockPaymentGateway;
import com.example.ecommerce.payment.PaymentGateway;
import com.example.ecommerce.service.OrderTimeoutService;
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
import java.sql.Timestamp;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class CouponOrderIntegrationTest {
    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private JdbcTemplate jdbcTemplate;
    @Autowired private UserService userService;
    @Autowired private UserMapper userMapper;
    @Autowired private PaymentGateway paymentGateway;
    @Autowired private OrderTimeoutService orderTimeoutService;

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
    void couponControllerClaimAndTrial() throws Exception {
        long templateId = insertTemplate("满 5000 减 500", 1, "5000.00", "500.00", null, null, 1, 10, 1);
        mockMvc.perform(post("/api/coupon/claim").param("templateId", String.valueOf(templateId)))
                .andExpect(status().isUnauthorized());

        User buyer = createUser("coupon-api-buyer");
        MockHttpSession session = sessionFor(buyer);
        long couponId = claim(session, templateId);

        mockMvc.perform(post("/api/coupon/claim").session(session)
                        .param("templateId", String.valueOf(templateId)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("COUPON_LIMIT_REACHED"));

        addCart(session);
        Long cartId = jdbcTemplate.queryForObject(
                "SELECT id FROM cart WHERE user_id = ?", Long.class, buyer.getId());
        String response = mockMvc.perform(post("/api/coupon/trial").session(session)
                        .contentType("application/json")
                        .content("{\"cartIds\":[" + cartId + "]}")
                )
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.goodsAmount").value(7999.00))
                .andExpect(jsonPath("$.data.discountAmount").value(500.00))
                .andExpect(jsonPath("$.data.payableAmount").value(7499.00))
                .andExpect(jsonPath("$.data.bestCouponId").value(couponId))
                .andReturn().getResponse().getContentAsString();
        assertThat(objectMapper.readTree(response).path("data").path("coupons").get(0)
                .path("available").asBoolean()).isTrue();
    }

    @Test
    void orderAppliesCouponAndPaymentRedeemsIt() throws Exception {
        User buyer = createUser("coupon-order-buyer");
        MockHttpSession session = sessionFor(buyer);
        long templateId = insertTemplate("满 5000 减 500", 1, "5000.00", "500.00", null, null, 1, 10, 1);
        long couponId = claim(session, templateId);

        addCart(session);
        Long cartId = jdbcTemplate.queryForObject(
                "SELECT id FROM cart WHERE user_id = ?", Long.class, buyer.getId());
        Long orderId = createOrder(session, Collections.singletonList(cartId),
                "coupon-order-key-0001", couponId);

        assertThat(jdbcTemplate.queryForObject(
                "SELECT goods_amount FROM \"order\" WHERE id = ?", BigDecimal.class, orderId))
                .isEqualByComparingTo("7999.00");
        assertThat(jdbcTemplate.queryForObject(
                "SELECT discount_amount FROM \"order\" WHERE id = ?", BigDecimal.class, orderId))
                .isEqualByComparingTo("500.00");
        assertThat(jdbcTemplate.queryForObject(
                "SELECT total_amount FROM \"order\" WHERE id = ?", BigDecimal.class, orderId))
                .isEqualByComparingTo("7499.00");
        assertThat(jdbcTemplate.queryForObject(
                "SELECT coupon_no FROM \"order\" WHERE id = ?", String.class, orderId)).isNotBlank();
        assertThat(jdbcTemplate.queryForObject(
                "SELECT status FROM user_coupon WHERE id = ?", Integer.class, couponId)).isEqualTo(1);
        assertThat(jdbcTemplate.queryForObject(
                "SELECT order_id FROM user_coupon WHERE id = ?", Long.class, couponId)).isEqualTo(orderId);
        assertThat(eventCount("LOCK")).isEqualTo(1);

        String paymentNo = createPayment(session, orderId, "coupon-pay-key-000001");
        assertThat(jdbcTemplate.queryForObject(
                "SELECT amount FROM payment WHERE payment_no = ?", BigDecimal.class, paymentNo))
                .isEqualByComparingTo("7499.00");

        Map<String, String> notify = ((MockPaymentGateway) paymentGateway)
                .buildSuccessNotify(paymentNo, "MOCKCOUPON0001", "7499.00");
        postNotify(notify).andExpect(status().isOk());

        assertThat(jdbcTemplate.queryForObject(
                "SELECT status FROM \"order\" WHERE id = ?", Integer.class, orderId)).isEqualTo(1);
        assertThat(jdbcTemplate.queryForObject(
                "SELECT status FROM user_coupon WHERE id = ?", Integer.class, couponId)).isEqualTo(2);
        assertThat(jdbcTemplate.queryForObject(
                "SELECT used_time FROM user_coupon WHERE id = ?", Timestamp.class, couponId)).isNotNull();
        assertThat(jdbcTemplate.queryForObject(
                "SELECT used_quantity FROM coupon_template WHERE id = ?", Integer.class, templateId))
                .isEqualTo(1);
        assertThat(eventCount("USE")).isEqualTo(1);
    }

    @Test
    void cancelOrderReleasesCoupon() throws Exception {
        User buyer = createUser("coupon-cancel-buyer");
        MockHttpSession session = sessionFor(buyer);
        long templateId = insertTemplate("满 5000 减 500", 1, "5000.00", "500.00", null, null, 1, 10, 1);
        long couponId = claim(session, templateId);

        addCart(session);
        Long cartId = jdbcTemplate.queryForObject(
                "SELECT id FROM cart WHERE user_id = ?", Long.class, buyer.getId());
        Long orderId = createOrder(session, Collections.singletonList(cartId),
                "coupon-cancel-key-001", couponId);

        mockMvc.perform(put("/api/order/{id}/status", orderId).session(session)
                        .param("action", "CANCEL"))
                .andExpect(status().isOk());

        assertThat(jdbcTemplate.queryForObject(
                "SELECT status FROM user_coupon WHERE id = ?", Integer.class, couponId)).isZero();
        assertThat(jdbcTemplate.queryForObject(
                "SELECT order_id FROM user_coupon WHERE id = ?", Long.class, couponId)).isNull();
        assertThat(jdbcTemplate.queryForObject(
                "SELECT discount_amount FROM user_coupon WHERE id = ?", BigDecimal.class, couponId)).isNull();
        assertThat(eventCount("RELEASE")).isEqualTo(1);

        // 券释放后可以重新用于试算
        addCart(session);
        Long newCartId = jdbcTemplate.queryForObject(
                "SELECT id FROM cart WHERE user_id = ?", Long.class, buyer.getId());
        mockMvc.perform(post("/api/coupon/trial").session(session)
                        .contentType("application/json")
                        .content("{\"cartIds\":[" + newCartId + "]}")
                )
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.bestCouponId").value(couponId));
    }

    @Test
    void timeoutCloseReleasesCoupon() throws Exception {
        User buyer = createUser("coupon-timeout-buyer");
        MockHttpSession session = sessionFor(buyer);
        long templateId = insertTemplate("满 5000 减 500", 1, "5000.00", "500.00", null, null, 1, 10, 1);
        long couponId = claim(session, templateId);

        addCart(session);
        Long cartId = jdbcTemplate.queryForObject(
                "SELECT id FROM cart WHERE user_id = ?", Long.class, buyer.getId());
        Long orderId = createOrder(session, Collections.singletonList(cartId),
                "coupon-timeout-key-001", couponId);
        jdbcTemplate.update("UPDATE \"order\" SET create_time = CURRENT_TIMESTAMP - INTERVAL '2 hours'"
                + " WHERE id = ?", orderId);

        assertThat(orderTimeoutService.closeIfExpired(orderId)).isTrue();
        assertThat(jdbcTemplate.queryForObject(
                "SELECT status FROM user_coupon WHERE id = ?", Integer.class, couponId)).isZero();
        assertThat(jdbcTemplate.queryForObject(
                "SELECT order_id FROM user_coupon WHERE id = ?", Long.class, couponId)).isNull();
        assertThat(eventCount("RELEASE")).isEqualTo(1);
    }

    @Test
    void orderRejectsForeignOrUsedCoupon() throws Exception {
        User owner = createUser("coupon-owner");
        User other = createUser("coupon-other");
        MockHttpSession ownerSession = sessionFor(owner);
        MockHttpSession otherSession = sessionFor(other);
        long templateId = insertTemplate("满 5000 减 500", 1, "5000.00", "500.00", null, null, 1, 10, 1);
        long couponId = claim(ownerSession, templateId);

        addCart(otherSession);
        Long otherCartId = jdbcTemplate.queryForObject(
                "SELECT id FROM cart WHERE user_id = ?", Long.class, other.getId());
        mockMvc.perform(post("/api/order/create").session(otherSession)
                        .contentType("application/json")
                        .content(orderPayload(Collections.singletonList(otherCartId),
                                "coupon-foreign-key-01", couponId)))
                .andExpect(status().isNotFound());

        addCart(ownerSession);
        Long ownerCartId = jdbcTemplate.queryForObject(
                "SELECT id FROM cart WHERE user_id = ?", Long.class, owner.getId());
        createOrder(ownerSession, Collections.singletonList(ownerCartId),
                "coupon-owner-key-0001", couponId);

        addCart(ownerSession);
        Long secondCartId = jdbcTemplate.queryForObject(
                "SELECT id FROM cart WHERE user_id = ?", Long.class, owner.getId());
        mockMvc.perform(post("/api/order/create").session(ownerSession)
                        .contentType("application/json")
                        .content(orderPayload(Collections.singletonList(secondCartId),
                                "coupon-reuse-key-0001", couponId)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("COUPON_NOT_USABLE"));
    }

    @Test
    void couponListReturnsOwnedCouponsWithEffectiveStatus() throws Exception {
        mockMvc.perform(get("/api/coupon/list")).andExpect(status().isUnauthorized());

        User buyer = createUser("coupon-list-buyer");
        MockHttpSession session = sessionFor(buyer);
        long templateA = insertTemplate("券 A", 1, "100.00", "10.00", null, null, 1, 10, 1);
        long templateB = insertTemplate("券 B", 1, "200.00", "20.00", null, null, 1, 10, 1);
        long couponA = claim(session, templateA);
        long couponB = claim(session, templateB);

        mockMvc.perform(get("/api/coupon/list").session(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(2))
                .andExpect(jsonPath("$.data[0].userCouponId").value((int) couponB))
                .andExpect(jsonPath("$.data[0].name").value("券 B"))
                .andExpect(jsonPath("$.data[0].faceAmount").value(20.00))
                .andExpect(jsonPath("$.data[0].status").value(0));

        jdbcTemplate.update("UPDATE user_coupon SET valid_start_time = CURRENT_TIMESTAMP - INTERVAL '2 days',"
                + " valid_end_time = CURRENT_TIMESTAMP - INTERVAL '1 day' WHERE id = ?", couponB);

        mockMvc.perform(get("/api/coupon/list").session(session).param("status", "3"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(1))
                .andExpect(jsonPath("$.data[0].userCouponId").value((int) couponB))
                .andExpect(jsonPath("$.data[0].status").value(3));
        mockMvc.perform(get("/api/coupon/list").session(session).param("status", "0"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(1))
                .andExpect(jsonPath("$.data[0].userCouponId").value((int) couponA));
    }

    @Test
    void fullRefundReturnsCouponToUnused() throws Exception {
        User buyer = createUser("coupon-refund-buyer");
        User admin = createAdmin("coupon-refund-admin");
        MockHttpSession buyerSession = sessionFor(buyer);
        MockHttpSession adminSession = sessionFor(admin);
        long templateId = insertTemplate("满 5000 减 500", 1, "5000.00", "500.00", null, null, 1, 10, 1);
        long couponId = claim(buyerSession, templateId);

        addCart(buyerSession);
        Long cartId = jdbcTemplate.queryForObject(
                "SELECT id FROM cart WHERE user_id = ?", Long.class, buyer.getId());
        Long orderId = createOrder(buyerSession, Collections.singletonList(cartId),
                "coupon-refund-key-001", couponId);
        payOrder(buyerSession, orderId);
        assertThat(jdbcTemplate.queryForObject(
                "SELECT status FROM user_coupon WHERE id = ?", Integer.class, couponId)).isEqualTo(2);
        assertThat(templateUsedQuantity(templateId)).isEqualTo(1);

        String refundNo = applyRefund(buyerSession, orderId, "7499.00", "全额退款退券");
        mockMvc.perform(post("/api/refund/{refundNo}/approve", refundNo).session(adminSession))
                .andExpect(status().isOk());

        assertThat(jdbcTemplate.queryForObject(
                "SELECT status FROM \"order\" WHERE id = ?", Integer.class, orderId))
                .isEqualTo(OrderStatus.REFUNDED);
        assertThat(jdbcTemplate.queryForObject(
                "SELECT status FROM user_coupon WHERE id = ?", Integer.class, couponId)).isZero();
        assertThat(jdbcTemplate.queryForObject(
                "SELECT order_id FROM user_coupon WHERE id = ?", Long.class, couponId)).isNull();
        assertThat(jdbcTemplate.queryForObject(
                "SELECT used_time FROM user_coupon WHERE id = ?", Timestamp.class, couponId)).isNull();
        assertThat(templateUsedQuantity(templateId)).isZero();
        assertThat(eventCount("RELEASE")).isEqualTo(1);
    }

    @Test
    void partialRefundKeepsCouponAndExpiredCouponReturnMarksExpired() throws Exception {
        User buyer = createUser("coupon-refund-expired-buyer");
        User admin = createAdmin("coupon-refund-expired-admin");
        MockHttpSession buyerSession = sessionFor(buyer);
        MockHttpSession adminSession = sessionFor(admin);
        long templateId = insertTemplate("满 5000 减 500", 1, "5000.00", "500.00", null, null, 1, 10, 1);
        long couponId = claim(buyerSession, templateId);

        addCart(buyerSession);
        Long cartId = jdbcTemplate.queryForObject(
                "SELECT id FROM cart WHERE user_id = ?", Long.class, buyer.getId());
        Long orderId = createOrder(buyerSession, Collections.singletonList(cartId),
                "coupon-refund-part-key-01", couponId);
        payOrder(buyerSession, orderId);

        String firstRefund = applyRefund(buyerSession, orderId, "100.00", "部分退款");
        mockMvc.perform(post("/api/refund/{refundNo}/approve", firstRefund).session(adminSession))
                .andExpect(status().isOk());
        assertThat(jdbcTemplate.queryForObject(
                "SELECT status FROM user_coupon WHERE id = ?", Integer.class, couponId)).isEqualTo(2);

        jdbcTemplate.update("UPDATE user_coupon SET valid_start_time = CURRENT_TIMESTAMP - INTERVAL '2 days',"
                + " valid_end_time = CURRENT_TIMESTAMP - INTERVAL '1 day' WHERE id = ?", couponId);
        String secondRefund = applyRefund(buyerSession, orderId, "7399.00", "退剩余金额");
        mockMvc.perform(post("/api/refund/{refundNo}/approve", secondRefund).session(adminSession))
                .andExpect(status().isOk());

        assertThat(jdbcTemplate.queryForObject(
                "SELECT status FROM \"order\" WHERE id = ?", Integer.class, orderId))
                .isEqualTo(OrderStatus.REFUNDED);
        assertThat(jdbcTemplate.queryForObject(
                "SELECT status FROM user_coupon WHERE id = ?", Integer.class, couponId)).isEqualTo(3);
        assertThat(jdbcTemplate.queryForObject(
                "SELECT order_id FROM user_coupon WHERE id = ?", Long.class, couponId)).isNull();
        assertThat(templateUsedQuantity(templateId)).isZero();
        assertThat(eventCount("EXPIRE")).isEqualTo(1);
    }

    private long insertTemplate(String name, int couponType, String thresholdAmount,
                                String discountAmount, String discountRate, String maxDiscountAmount,
                                int scopeType, int totalQuantity, int perUserLimit) {
        Timestamp validStart = new Timestamp(System.currentTimeMillis() - 3600_000L);
        Timestamp validEnd = new Timestamp(System.currentTimeMillis() + 86400_000L);
        return jdbcTemplate.queryForObject("INSERT INTO coupon_template (name, coupon_type,"
                        + " threshold_amount, discount_amount, discount_rate, max_discount_amount,"
                        + " scope_type, total_quantity, issued_quantity, used_quantity, per_user_limit,"
                        + " receive_start_time, receive_end_time, validity_type, valid_start_time,"
                        + " valid_end_time, valid_days, status, description, create_time, update_time)"
                        + " VALUES (?, ?, CAST(? AS NUMERIC), CAST(? AS NUMERIC), CAST(? AS NUMERIC),"
                        + " CAST(? AS NUMERIC), ?, ?, 0, 0, ?, CURRENT_TIMESTAMP - INTERVAL '1 hour',"
                        + " CURRENT_TIMESTAMP + INTERVAL '1 day', 1, ?, ?, NULL, 1, ?,"
                        + " CURRENT_TIMESTAMP, CURRENT_TIMESTAMP) RETURNING id",
                Long.class, name, couponType, thresholdAmount, discountAmount, discountRate,
                maxDiscountAmount, scopeType, totalQuantity, perUserLimit, validStart, validEnd, name);
    }

    private long claim(MockHttpSession session, long templateId) throws Exception {
        String response = mockMvc.perform(post("/api/coupon/claim").session(session)
                        .param("templateId", String.valueOf(templateId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.couponNo").isString())
                .andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(response).path("data").path("userCouponId").asLong();
    }

    private void addCart(MockHttpSession session) throws Exception {
        mockMvc.perform(post("/api/cart/add").session(session)
                        .param("productId", "1").param("quantity", "1"))
                .andExpect(status().isOk());
    }

    private Long createOrder(MockHttpSession session, java.util.List<Long> cartIds,
                             String key, Long userCouponId) throws Exception {
        String response = mockMvc.perform(post("/api/order/create").session(session)
                        .contentType("application/json")
                        .content(orderPayload(cartIds, key, userCouponId)))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(response).path("data").path("orderId").asLong();
    }

    private String orderPayload(java.util.List<Long> cartIds, String key, Long userCouponId) throws Exception {
        Map<String, Object> payload = new HashMap<>();
        payload.put("cartIds", cartIds);
        payload.put("recipientName", "Test User");
        payload.put("recipientPhone", "13800000000");
        payload.put("recipientAddress", "Test Address");
        payload.put("idempotencyKey", key);
        if (userCouponId != null) {
            payload.put("userCouponId", userCouponId);
        }
        return objectMapper.writeValueAsString(payload);
    }

    private String createPayment(MockHttpSession session, Long orderId, String key) throws Exception {
        String response = mockMvc.perform(post("/api/payment/create").session(session)
                        .contentType("application/json")
                        .content("{\"orderId\":" + orderId + ",\"idempotencyKey\":\"" + key + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.paymentNo").isString())
                .andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(response).path("data").path("paymentNo").asText();
    }

    private ResultActions postNotify(Map<String, String> params) throws Exception {
        MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
        params.forEach(form::add);
        return mockMvc.perform(post("/api/payment/notify/mock")
                .contentType("application/x-www-form-urlencoded")
                .params(form));
    }

    private void payOrder(MockHttpSession session, Long orderId) throws Exception {
        String paymentNo = createPayment(session, orderId, "coupon-pay-key-" + orderId);
        BigDecimal total = jdbcTemplate.queryForObject(
                "SELECT total_amount FROM \"order\" WHERE id = ?", BigDecimal.class, orderId);
        Map<String, String> notify = ((MockPaymentGateway) paymentGateway)
                .buildSuccessNotify(paymentNo, "MOCKPAY" + orderId, total.toPlainString());
        postNotify(notify).andExpect(status().isOk());
    }

    private String applyRefund(MockHttpSession session, Long orderId, String amount,
                               String reason) throws Exception {
        Map<String, Object> payload = new HashMap<>();
        payload.put("orderId", orderId);
        payload.put("amount", new BigDecimal(amount));
        payload.put("reason", reason);
        String response = mockMvc.perform(post("/api/refund/apply").session(session)
                        .contentType("application/json")
                        .content(objectMapper.writeValueAsString(payload)))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(response).path("data").path("refundNo").asText();
    }

    private int templateUsedQuantity(long templateId) {
        Integer value = jdbcTemplate.queryForObject(
                "SELECT used_quantity FROM coupon_template WHERE id = ?", Integer.class, templateId);
        return value == null ? -1 : value;
    }

    private int eventCount(String action) {
        Integer value = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM coupon_event_log WHERE action = ?", Integer.class, action);
        return value == null ? 0 : value;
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
