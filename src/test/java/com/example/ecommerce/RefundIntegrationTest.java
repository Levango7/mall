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
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;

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
class RefundIntegrationTest {
    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private JdbcTemplate jdbcTemplate;
    @Autowired private UserService userService;
    @Autowired private UserMapper userMapper;
    @Autowired private PaymentGateway paymentGateway;

    @BeforeEach
    void cleanDatabase() {
        jdbcTemplate.execute("TRUNCATE TABLE refund, payment_notify_log, payment, order_item, \"order\", cart, \"user\""
                + " RESTART IDENTITY CASCADE");
        jdbcTemplate.update("DELETE FROM product WHERE id > 8");
        jdbcTemplate.update("UPDATE product SET stock = 100, status = 1 WHERE id = 1");
    }

    @Test
    void adminApprovalRefundsPaymentAndRestoresStock() throws Exception {
        User buyer = createUser("refund-buyer");
        User admin = createAdmin("refund-admin");
        MockHttpSession buyerSession = sessionFor(buyer);
        MockHttpSession adminSession = sessionFor(admin);
        Long orderId = createOrder(buyerSession, buyer.getId(), "idem-refund-approve-0001");
        String paymentNo = createPayment(buyerSession, orderId, "idem-refund-approve-0002");
        pay(paymentNo, "MOCKTRADEREF0001");
        assertThat(stock()).isEqualTo(99);

        String refundNo = applyRefund(buyerSession, orderId, "不想要了");
        assertThat(count("SELECT COUNT(*) FROM refund WHERE refund_no = '" + refundNo + "' AND status = 0"))
                .isEqualTo(1);
        assertThat(count("SELECT COUNT(*) FROM \"order\" WHERE id = " + orderId + " AND status = 1")).isEqualTo(1);

        mockMvc.perform(post("/api/refund/{refundNo}/approve", refundNo).session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"remark\":\"同意退款\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value(2))
                .andExpect(jsonPath("$.data.statusText").value("退款成功"));

        assertThat(count("SELECT COUNT(*) FROM refund WHERE refund_no = '" + refundNo + "' AND status = 2"))
                .isEqualTo(1);
        assertThat(count("SELECT COUNT(*) FROM payment WHERE payment_no = '" + paymentNo + "' AND status = 4"))
                .isEqualTo(1);
        assertThat(count("SELECT COUNT(*) FROM \"order\" WHERE id = " + orderId + " AND status = 5")).isEqualTo(1);
        assertThat(stock()).isEqualTo(100);

        // 退款后不可再次申请
        mockMvc.perform(post("/api/refund/apply").session(buyerSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"orderId\":" + orderId + ",\"reason\":\"重复申请\"}"))
                .andExpect(status().isConflict());
    }

    @Test
    void refundIsRejectedForUnpaidOrForeignOrder() throws Exception {
        User buyer = createUser("refund-unpaid");
        User other = createUser("refund-other");
        MockHttpSession buyerSession = sessionFor(buyer);
        Long orderId = createOrder(buyerSession, buyer.getId(), "idem-refund-unpaid-00001");

        mockMvc.perform(post("/api/refund/apply").session(buyerSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"orderId\":" + orderId + ",\"reason\":\"未支付\"}"))
                .andExpect(status().isConflict());

        String paymentNo = createPayment(buyerSession, orderId, "idem-refund-unpaid-00002");
        pay(paymentNo, "MOCKTRADEREF0002");

        mockMvc.perform(post("/api/refund/apply").session(sessionFor(other))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"orderId\":" + orderId + ",\"reason\":\"越权\"}"))
                .andExpect(status().isNotFound());
        assertThat(count("SELECT COUNT(*) FROM refund")).isZero();
    }

    @Test
    void duplicateApplicationIsRejectedWhileOneIsActive() throws Exception {
        User buyer = createUser("refund-duplicate");
        MockHttpSession session = sessionFor(buyer);
        Long orderId = createPaidOrder(session, buyer.getId(), "idem-refund-dup-000001", "MOCKTRADEREF0003");

        applyRefund(session, orderId, "第一次申请");
        mockMvc.perform(post("/api/refund/apply").session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"orderId\":" + orderId + ",\"reason\":\"第二次申请\"}"))
                .andExpect(status().isConflict());
        assertThat(count("SELECT COUNT(*) FROM refund")).isEqualTo(1);
    }

    @Test
    void buyerCannotApproveOrRejectRefund() throws Exception {
        User buyer = createUser("refund-forbidden");
        MockHttpSession session = sessionFor(buyer);
        Long orderId = createPaidOrder(session, buyer.getId(), "idem-refund-forbid-00001", "MOCKTRADEREF0004");
        String refundNo = applyRefund(session, orderId, "申请退款");

        mockMvc.perform(post("/api/refund/{refundNo}/approve", refundNo).session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"remark\":\"自审\"}"))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/api/refund/{refundNo}/reject", refundNo).session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"remark\":\"自拒\"}"))
                .andExpect(status().isForbidden());
        assertThat(count("SELECT COUNT(*) FROM refund WHERE refund_no = '" + refundNo + "' AND status = 0"))
                .isEqualTo(1);
    }

    @Test
    void rejectedRefundAllowsReapply() throws Exception {
        User buyer = createUser("refund-reject");
        User admin = createAdmin("refund-reject-admin");
        MockHttpSession buyerSession = sessionFor(buyer);
        Long orderId = createPaidOrder(buyerSession, buyer.getId(), "idem-refund-reject-00001", "MOCKTRADEREF0005");
        String refundNo = applyRefund(buyerSession, orderId, "申请退款");

        mockMvc.perform(post("/api/refund/{refundNo}/reject", refundNo).session(sessionFor(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"remark\":\"不符合条件\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value(4))
                .andExpect(jsonPath("$.data.auditRemark").value("不符合条件"));

        assertThat(count("SELECT COUNT(*) FROM \"order\" WHERE id = " + orderId + " AND status = 1")).isEqualTo(1);
        assertThat(stock()).isEqualTo(99);

        String second = applyRefund(buyerSession, orderId, "再次申请");
        assertThat(second).isNotEqualTo(refundNo);
        assertThat(count("SELECT COUNT(*) FROM refund WHERE order_id = " + orderId)).isEqualTo(2);
    }

    @Test
    void buyerCanCancelPendingRefund() throws Exception {
        User buyer = createUser("refund-cancel");
        MockHttpSession session = sessionFor(buyer);
        Long orderId = createPaidOrder(session, buyer.getId(), "idem-refund-cancel-00001", "MOCKTRADEREF0006");
        String refundNo = applyRefund(session, orderId, "申请退款");

        mockMvc.perform(post("/api/refund/{refundNo}/cancel", refundNo).session(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value(5));

        mockMvc.perform(post("/api/refund/{refundNo}/cancel", refundNo).session(session))
                .andExpect(status().isConflict());
        assertThat(count("SELECT COUNT(*) FROM \"order\" WHERE id = " + orderId + " AND status = 1")).isEqualTo(1);
    }

    @Test
    void orderActionsAreBlockedWhileRefundIsPending() throws Exception {
        User buyer = createUser("refund-block");
        User admin = createAdmin("refund-block-admin");
        MockHttpSession buyerSession = sessionFor(buyer);
        Long orderId = createPaidOrder(buyerSession, buyer.getId(), "idem-refund-block-000001", "MOCKTRADEREF0007");
        applyRefund(buyerSession, orderId, "申请退款");

        mockMvc.perform(put("/api/order/{id}/status", orderId).session(sessionFor(admin)).param("action", "SHIP"))
                .andExpect(status().isConflict());
        assertThat(count("SELECT COUNT(*) FROM \"order\" WHERE id = " + orderId + " AND status = 1")).isEqualTo(1);
    }

    @Test
    void refundListIsScopedToOwnerAndVisibleToAdmin() throws Exception {
        User buyer = createUser("refund-list");
        User other = createUser("refund-list-other");
        User admin = createAdmin("refund-list-admin");
        MockHttpSession buyerSession = sessionFor(buyer);
        Long orderId = createPaidOrder(buyerSession, buyer.getId(), "idem-refund-list-0000001", "MOCKTRADEREF0008");
        String refundNo = applyRefund(buyerSession, orderId, "申请退款");

        mockMvc.perform(get("/api/refund/list").session(buyerSession))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(1));
        mockMvc.perform(get("/api/refund/list").session(sessionFor(other)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(0));
        mockMvc.perform(get("/api/refund/list").session(sessionFor(admin)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(1));
        mockMvc.perform(get("/api/refund/detail").session(sessionFor(other)).param("refundNo", refundNo))
                .andExpect(status().isNotFound());
    }

    @Test
    void duplicateSuccessCallbackAfterRefundDoesNotReopenPayment() throws Exception {
        User buyer = createUser("refund-notify");
        User admin = createAdmin("refund-notify-admin");
        MockHttpSession buyerSession = sessionFor(buyer);
        Long orderId = createOrder(buyerSession, buyer.getId(), "idem-refund-notify-000001");
        String paymentNo = createPayment(buyerSession, orderId, "idem-refund-notify-000002");
        pay(paymentNo, "MOCKTRADEREF0009");
        String refundNo = applyRefund(buyerSession, orderId, "申请退款");
        mockMvc.perform(post("/api/refund/{refundNo}/approve", refundNo).session(sessionFor(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"remark\":\"同意\"}"))
                .andExpect(status().isOk());

        Map<String, String> notify = ((MockPaymentGateway) paymentGateway)
                .buildSuccessNotify(paymentNo, "MOCKTRADEREF0009", "7999.00");
        MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
        notify.forEach(form::add);
        mockMvc.perform(post("/api/payment/notify")
                        .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                        .params(form))
                .andExpect(status().isOk())
                .andExpect(result -> assertThat(result.getResponse().getContentAsString()).isEqualTo("success"));

        assertThat(count("SELECT COUNT(*) FROM payment WHERE payment_no = '" + paymentNo + "' AND status = 4"))
                .isEqualTo(1);
        assertThat(count("SELECT COUNT(*) FROM \"order\" WHERE id = " + orderId + " AND status = 5")).isEqualTo(1);
        assertThat(stock()).isEqualTo(100);
    }

    private void pay(String paymentNo, String tradeNo) throws Exception {
        Map<String, String> notify = ((MockPaymentGateway) paymentGateway)
                .buildSuccessNotify(paymentNo, tradeNo, "7999.00");
        MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
        notify.forEach(form::add);
        mockMvc.perform(post("/api/payment/notify")
                        .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                        .params(form))
                .andExpect(status().isOk());
    }

    private String applyRefund(MockHttpSession session, Long orderId, String reason) throws Exception {
        String response = mockMvc.perform(post("/api/refund/apply").session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"orderId\":" + orderId + ",\"reason\":\"" + reason + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value(0))
                .andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(response).path("data").path("refundNo").asText();
    }

    private Long createPaidOrder(MockHttpSession session, Long userId, String orderKey, String tradeNo)
            throws Exception {
        Long orderId = createOrder(session, userId, orderKey);
        String paymentNo = createPayment(session, orderId, orderKey + "-pay");
        pay(paymentNo, tradeNo);
        return orderId;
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

    private Long createOrder(MockHttpSession session, Long userId, String key) throws Exception {
        mockMvc.perform(post("/api/cart/add").session(session)
                        .param("productId", "1").param("quantity", "1"))
                .andExpect(status().isOk());
        Long cartId = jdbcTemplate.queryForObject(
                "SELECT id FROM cart WHERE user_id = ? AND product_id = 1", Long.class, userId);
        Map<String, Object> payload = new HashMap<>();
        payload.put("cartIds", Collections.singletonList(cartId));
        payload.put("recipientName", "Test User");
        payload.put("recipientPhone", "13800000000");
        payload.put("recipientAddress", "Test Address");
        payload.put("idempotencyKey", key);
        String response = mockMvc.perform(post("/api/order/create").session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(payload)))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(response).path("data").path("orderId").asLong();
    }

    private String createPayment(MockHttpSession session, Long orderId, String key) throws Exception {
        String response = mockMvc.perform(post("/api/payment/create").session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"orderId\":" + orderId + ",\"idempotencyKey\":\"" + key + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.paymentNo").isString())
                .andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(response).path("data").path("paymentNo").asText();
    }

    private int stock() {
        Integer value = jdbcTemplate.queryForObject("SELECT stock FROM product WHERE id = 1", Integer.class);
        return value == null ? 0 : value;
    }

    private int count(String sql) {
        Integer value = jdbcTemplate.queryForObject(sql, Integer.class);
        return value == null ? 0 : value;
    }
}
