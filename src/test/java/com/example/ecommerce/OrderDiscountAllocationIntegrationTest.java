package com.example.ecommerce;

import com.example.ecommerce.common.CurrentUser;
import com.example.ecommerce.entity.User;
import com.example.ecommerce.mapper.UserMapper;
import com.example.ecommerce.service.UserService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** 新订单优惠券明细分摊与多笔明细退款尾差 */
@SpringBootTest
@AutoConfigureMockMvc
class OrderDiscountAllocationIntegrationTest {
    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private JdbcTemplate jdbcTemplate;
    @Autowired private UserService userService;
    @Autowired private UserMapper userMapper;

    @BeforeEach
    void cleanUp() {
        jdbcTemplate.execute("TRUNCATE TABLE refund_item, refund, payment_notify_log, payment,"
                + " order_item, \"order\", cart, coupon_event_log, user_coupon, coupon_scope,"
                + " coupon_template, user_address, \"user\" RESTART IDENTITY CASCADE");
        jdbcTemplate.update("UPDATE product SET stock = 100, status = 1 WHERE id IN (1, 2)");
    }

    @Test
    void couponDiscountIsAllocatedAcrossOrderItemsWithCentRemainder() throws Exception {
        User buyer = createUser("discount-allocation-buyer");
        User admin = createAdmin("discount-allocation-admin");
        MockHttpSession buyerSession = sessionFor(buyer);
        MockHttpSession adminSession = sessionFor(admin);
        long templateId = createTenYuanCoupon(adminSession);
        long userCouponId = claimCoupon(buyerSession, templateId);

        long cartOne = addToCart(buyerSession, 1);
        long cartTwo = addToCart(buyerSession, 2);
        Map<String, Object> order = new LinkedHashMap<>();
        order.put("cartIds", Arrays.asList(cartOne, cartTwo));
        order.put("recipientName", "分摊测试");
        order.put("recipientPhone", "13800000000");
        order.put("recipientAddress", "测试地址");
        order.put("idempotencyKey", "discount-allocation-order-1");
        order.put("userCouponId", userCouponId);

        String response = mockMvc.perform(post("/api/order/create").session(buyerSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(order)))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8);
        long orderId = objectMapper.readTree(response).path("data").path("orderId").asLong();

        BigDecimal totalDiscount = jdbcTemplate.queryForObject(
                "SELECT COALESCE(SUM(discount_amount),0) FROM order_item WHERE order_id = ?",
                BigDecimal.class, orderId);
        BigDecimal orderDiscount = jdbcTemplate.queryForObject(
                "SELECT discount_amount FROM \"order\" WHERE id = ?", BigDecimal.class, orderId);
        assertThat(totalDiscount).isEqualByComparingTo(orderDiscount);
        assertThat(totalDiscount).isEqualByComparingTo("10.00");

        List<Map<String, Object>> items = jdbcTemplate.queryForList(
                "SELECT price * quantity AS gross, discount_amount FROM order_item WHERE order_id = ?",
                orderId);
        for (Map<String, Object> item : items) {
            assertThat(((BigDecimal) item.get("discount_amount")).compareTo((BigDecimal) item.get("gross")))
                    .isLessThanOrEqualTo(0);
        }
    }

    @Test
    void multipleItemizedRefundsLeaveNoCentRemainderAndReturnCouponOnlyAtFinalRefund() throws Exception {
        User buyer = createUser("discount-refund-buyer");
        User admin = createAdmin("discount-refund-admin");
        MockHttpSession buyerSession = sessionFor(buyer);
        MockHttpSession adminSession = sessionFor(admin);

        // 直接构造两个数量的订单，优惠 10 元，净支付 190 元，便于验证 95/件的整除与尾差。
        long templateId = createTenYuanCoupon(adminSession);
        long userCouponId = claimCoupon(buyerSession, templateId);
        String couponNo = jdbcTemplate.queryForObject("SELECT coupon_no FROM user_coupon WHERE id = ?",
                String.class, userCouponId);
        long orderId = insertPaidOrder(buyer.getId(), 2, new BigDecimal("200.00"),
                new BigDecimal("10.00"));
        jdbcTemplate.update("UPDATE \"order\" SET coupon_no = ? WHERE id = ?", couponNo, orderId);
        jdbcTemplate.update("UPDATE user_coupon SET status = 2, order_id = ?, discount_amount = 10.00,"
                + " used_time = CURRENT_TIMESTAMP WHERE id = ?", orderId, userCouponId);
        jdbcTemplate.update("UPDATE coupon_template SET used_quantity = 1 WHERE id = ?", templateId);
        long itemId = jdbcTemplate.queryForObject(
                "INSERT INTO order_item (order_id, product_id, product_name, price, quantity,"
                        + " discount_amount, refunded_quantity, refunded_amount)"
                        + " VALUES (?, 1, '分摊退款测试', 100.00, 2, 10.00, 0, 0) RETURNING id",
                Long.class, orderId);
        long paymentId = insertPayment(orderId, buyer.getId(), new BigDecimal("190.00"));

        String first = applyAndApprove(buyerSession, adminSession, orderId, itemId, 1);
        assertThat(refundStatus(first)).isEqualTo(2);
        assertThat(jdbcTemplate.queryForObject("SELECT status FROM \"order\" WHERE id = ?",
                Integer.class, orderId)).isEqualTo(1);
        assertThat(jdbcTemplate.queryForObject("SELECT status FROM user_coupon WHERE id = ?",
                Integer.class, userCouponId)).isEqualTo(2);
        assertThat(jdbcTemplate.queryForObject(
                "SELECT COALESCE(SUM(refunded_amount),0) FROM order_item WHERE id = ?",
                BigDecimal.class, itemId)).isEqualByComparingTo("95.00");

        String second = applyAndApprove(buyerSession, adminSession, orderId, itemId, 1);
        assertThat(refundStatus(second)).isEqualTo(2);
        BigDecimal refundedAmount = jdbcTemplate.queryForObject(
                "SELECT refunded_amount FROM order_item WHERE id = ?", BigDecimal.class, itemId);
        assertThat(refundedAmount).isEqualByComparingTo("190.00");
        assertThat(jdbcTemplate.queryForObject("SELECT status FROM \"order\" WHERE id = ?",
                Integer.class, orderId)).isEqualTo(5);
        assertThat(jdbcTemplate.queryForObject("SELECT status FROM payment WHERE id = ?",
                Integer.class, paymentId)).isEqualTo(4);
        assertThat(jdbcTemplate.queryForObject("SELECT status FROM user_coupon WHERE id = ?",
                Integer.class, userCouponId)).isZero();
        assertThat(jdbcTemplate.queryForObject("SELECT order_id FROM user_coupon WHERE id = ?",
                Long.class, userCouponId)).isNull();
        assertThat(jdbcTemplate.queryForObject("SELECT used_quantity FROM coupon_template WHERE id = ?",
                Integer.class, templateId)).isZero();
    }

    private String applyAndApprove(MockHttpSession buyer, MockHttpSession admin,
                                   long orderId, long itemId, int quantity) throws Exception {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("orderId", orderId);
        payload.put("refundType", 1);
        payload.put("reason", "多次部分退款");
        Map<String, Object> item = new LinkedHashMap<>();
        item.put("orderItemId", itemId);
        item.put("quantity", quantity);
        payload.put("items", Collections.singletonList(item));
        String response = mockMvc.perform(post("/api/refund/apply").session(buyer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(payload)))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8);
        String refundNo = objectMapper.readTree(response).path("data").path("refundNo").asText();
        mockMvc.perform(post("/api/refund/{refundNo}/approve", refundNo).session(admin)
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isOk());
        return refundNo;
    }

    private int refundStatus(String refundNo) {
        return jdbcTemplate.queryForObject("SELECT status FROM refund WHERE refund_no = ?",
                Integer.class, refundNo);
    }

    private long createTenYuanCoupon(MockHttpSession adminSession) throws Exception {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("name", "分摊测试券");
        payload.put("couponType", 1);
        payload.put("thresholdAmount", 0);
        payload.put("discountAmount", 10);
        payload.put("scopeType", 1);
        payload.put("totalQuantity", 100);
        payload.put("perUserLimit", 1);
        Date now = new Date();
        payload.put("receiveStartTime", new Date(now.getTime() - 60_000));
        payload.put("receiveEndTime", new Date(now.getTime() + 86400000L));
        payload.put("validityType", 2);
        payload.put("validDays", 7);
        payload.put("status", 1);
        payload.put("description", "测试");
        String response = mockMvc.perform(post("/api/admin/coupon/templates").session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(payload)))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8);
        return objectMapper.readTree(response).path("data").path("id").asLong();
    }

    private long claimCoupon(MockHttpSession session, long templateId) throws Exception {
        String response = mockMvc.perform(post("/api/coupon/claim").session(session)
                        .param("templateId", String.valueOf(templateId)))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8);
        return objectMapper.readTree(response).path("data").path("userCouponId").asLong();
    }

    private long addToCart(MockHttpSession session, long productId) throws Exception {
        mockMvc.perform(post("/api/cart/add").session(session)
                        .param("productId", String.valueOf(productId)).param("quantity", "1"))
                .andExpect(status().isOk());
        return jdbcTemplate.queryForObject("SELECT id FROM cart WHERE user_id = ? AND product_id = ?",
                Long.class, sessionUserId(session), productId);
    }

    private long sessionUserId(MockHttpSession session) {
        User user = (User) session.getAttribute(CurrentUser.SESSION_KEY);
        return user.getId();
    }

    private long insertPaidOrder(long userId, int quantity, BigDecimal goods, BigDecimal discount) {
        long orderId = jdbcTemplate.queryForObject("INSERT INTO \"order\" (order_no, user_id, total_amount,"
                        + " goods_amount, discount_amount, recipient_name, recipient_phone, recipient_address,"
                        + " status, idempotency_key, create_time, update_time)"
                        + " VALUES (?, ?, ?, ?, ?, '测试', '13800000000', '地址', 1, ?, CURRENT_TIMESTAMP,"
                        + " CURRENT_TIMESTAMP) RETURNING id", Long.class,
                "ORDALLOC" + System.nanoTime(), userId, goods.subtract(discount), goods, discount,
                "alloc-" + System.nanoTime());
        assertThat(quantity).isPositive();
        return orderId;
    }

    private long insertPayment(long orderId, long userId, BigDecimal amount) {
        return jdbcTemplate.queryForObject("INSERT INTO payment (payment_no, order_id, user_id, provider,"
                        + " amount, status, channel_trade_no, idempotency_key, paid_time, expire_time,"
                        + " create_time, update_time) VALUES (?, ?, ?, 'MOCK', ?, 1, ?, ?, CURRENT_TIMESTAMP,"
                        + " CURRENT_TIMESTAMP + INTERVAL '30 minutes', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)"
                        + " RETURNING id", Long.class, "PAYALLOC" + System.nanoTime(), orderId, userId,
                amount, "TRADE" + System.nanoTime(), "payalloc-" + System.nanoTime());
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
