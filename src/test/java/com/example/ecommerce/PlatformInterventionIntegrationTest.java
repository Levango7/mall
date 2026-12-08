package com.example.ecommerce;

import com.example.ecommerce.common.CurrentUser;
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
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.util.HashMap;
import java.util.Map;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** 售后平台介入：状态限制、归属校验、重复申请与管理员可见 */
@SpringBootTest
@AutoConfigureMockMvc
class PlatformInterventionIntegrationTest {
    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private JdbcTemplate jdbcTemplate;
    @Autowired private UserService userService;
    @Autowired private UserMapper userMapper;

    @BeforeEach
    void cleanUp() {
        jdbcTemplate.execute("TRUNCATE TABLE refund, payment, \"order\", \"user\" RESTART IDENTITY CASCADE");
    }

    @Test
    void buyerCanRequestInterventionOnRejectedRefund() throws Exception {
        User user = createUser("platform-owner", 0);
        MockHttpSession session = sessionFor(user);
        long orderId = createOrder(user.getId());
        long paymentId = createPayment(user.getId(), orderId, "PAYPLATFORM1");
        String refundNo = createRefund(user.getId(), orderId, paymentId, "PAYPLATFORM1", 4, "RFPLATFORM1");

        mockMvc.perform(post("/api/refund/{refundNo}/platform-intervention", refundNo).session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(payload("商家拒绝后未处理，申请平台介入"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.platformIntervened").value(true))
                .andExpect(jsonPath("$.data.platformReason").value("商家拒绝后未处理，申请平台介入"));

        mockMvc.perform(post("/api/refund/{refundNo}/platform-intervention", refundNo).session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(payload("重复申请"))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("PLATFORM_INTERVENED"));
    }

    @Test
    void interventionChecksOwnershipStatusAndValidation() throws Exception {
        User owner = createUser("platform-owner-2", 0);
        User other = createUser("platform-other", 0);
        User admin = createUser("platform-admin", 1);
        MockHttpSession ownerSession = sessionFor(owner);
        MockHttpSession otherSession = sessionFor(other);
        MockHttpSession adminSession = sessionFor(admin);

        long orderId = createOrder(owner.getId());
        long paymentId = createPayment(owner.getId(), orderId, "PAYPLATFORM2");
        String rejected = createRefund(owner.getId(), orderId, paymentId, "PAYPLATFORM2", 4, "RFPLATFORM2");

        // 他人不可见
        mockMvc.perform(post("/api/refund/{refundNo}/platform-intervention", rejected).session(otherSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(payload("越权申请"))))
                .andExpect(status().isNotFound());

        // 原因必填
        mockMvc.perform(post("/api/refund/{refundNo}/platform-intervention", rejected).session(ownerSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(payload("   "))))
                .andExpect(status().isBadRequest());

        // 管理员可查看申请标记
        mockMvc.perform(post("/api/refund/{refundNo}/platform-intervention", rejected).session(ownerSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(payload("等待平台处理"))))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/refund/detail").param("refundNo", rejected).session(adminSession))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.platformIntervened").value(true));

        // 已成功退款不可申请介入
        long secondOrderId = createOrder(owner.getId());
        long secondPaymentId = createPayment(owner.getId(), secondOrderId, "PAYPLATFORM3");
        String success = createRefund(owner.getId(), secondOrderId, secondPaymentId,
                "PAYPLATFORM3", 2, "RFPLATFORM3");
        mockMvc.perform(post("/api/refund/{refundNo}/platform-intervention", success).session(ownerSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(payload("已成功还想介入"))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("PLATFORM_NOT_ALLOWED"));
    }

    private Map<String, Object> payload(String reason) {
        Map<String, Object> payload = new HashMap<>();
        payload.put("reason", reason);
        return payload;
    }

    private long createOrder(Long userId) {
        Long id = jdbcTemplate.queryForObject(
                "INSERT INTO \"order\" (order_no, user_id, total_amount, recipient_name, "
                        + "recipient_phone, recipient_address, status, create_time, update_time) "
                        + "VALUES (?, ?, ?, ?, ?, ?, 3, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP) RETURNING id",
                Long.class, "PLATFORMORDER" + System.nanoTime(), userId,
                new BigDecimal("99.00"), "张三", "13800000000", "测试收货地址");
        return id == null ? 0L : id;
    }

    private long createPayment(Long userId, long orderId, String paymentNo) {
        Long id = jdbcTemplate.queryForObject(
                "INSERT INTO payment (payment_no, order_id, user_id, provider, amount, status, "
                        + "idempotency_key, paid_time, create_time, update_time) "
                        + "VALUES (?, ?, ?, 'mock', ?, 1, ?, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, "
                        + "CURRENT_TIMESTAMP) RETURNING id",
                Long.class, paymentNo, orderId, userId, new BigDecimal("99.00"),
                "IDEMP" + System.nanoTime());
        return id == null ? 0L : id;
    }

    private String createRefund(Long userId, long orderId, long paymentId, String paymentNo,
                               int status, String refundNo) {
        jdbcTemplate.update(
                "INSERT INTO refund (refund_no, payment_id, payment_no, order_id, user_id, provider, "
                        + "amount, status, refund_type, itemized, reason, apply_time, create_time, "
                        + "update_time) VALUES (?, ?, ?, ?, ?, 'mock', ?, ?, 1, TRUE, '测试售后', "
                        + "CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)",
                refundNo, paymentId, paymentNo, orderId, userId, new BigDecimal("99.00"), status);
        return refundNo;
    }

    private User createUser(String username, int role) {
        User user = new User();
        user.setUsername(username);
        user.setPassword("Secret123");
        user.setEmail(username + "@example.com");
        user.setPhone("13800000000");
        user.setAddress("Test Address");
        userService.register(user);
        User saved = userMapper.findByUsername(username);
        if (role != 0) {
            jdbcTemplate.update("UPDATE \"user\" SET role = ? WHERE id = ?", role, saved.getId());
            saved.setRole(role);
        }
        return saved;
    }

    private MockHttpSession sessionFor(User user) {
        MockHttpSession session = new MockHttpSession();
        session.setAttribute(CurrentUser.SESSION_KEY, user);
        return session;
    }
}
