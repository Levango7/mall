package com.example.ecommerce;

import com.example.ecommerce.common.CurrentUser;
import com.example.ecommerce.dto.CreateOrderRequest;
import com.example.ecommerce.dto.PaymentCreateRequest;
import com.example.ecommerce.dto.PaymentView;
import com.example.ecommerce.entity.PaymentNotifyLog;
import com.example.ecommerce.entity.User;
import com.example.ecommerce.mapper.PaymentNotifyLogMapper;
import com.example.ecommerce.mapper.UserMapper;
import com.example.ecommerce.payment.PaymentUrls;
import com.example.ecommerce.service.CartService;
import com.example.ecommerce.service.OrderService;
import com.example.ecommerce.service.PaymentService;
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
import org.springframework.test.web.servlet.MvcResult;

import java.math.BigDecimal;
import java.util.Collections;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class PaymentOpsIntegrationTest {
    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private JdbcTemplate jdbcTemplate;
    @Autowired private UserService userService;
    @Autowired private UserMapper userMapper;
    @Autowired private CartService cartService;
    @Autowired private OrderService orderService;
    @Autowired private PaymentService paymentService;
    @Autowired private PaymentNotifyLogMapper paymentNotifyLogMapper;

    @BeforeEach
    void setUp() {
        jdbcTemplate.execute("TRUNCATE TABLE payment_notify_log, refund, payment, order_item, \"order\", cart, \"user\""
                + " RESTART IDENTITY CASCADE");
        jdbcTemplate.update("UPDATE product SET stock = 100, status = 1 WHERE id = 1");
    }

    @Test
    void adminOnlyEndpointsRejectNormalUsers() throws Exception {
        User buyer = createUser("ops-buyer");
        MockHttpSession buyerSession = sessionFor(buyer);

        mockMvc.perform(get("/api/admin/payment/list").session(buyerSession))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/admin/payment/detail").session(buyerSession)
                        .param("paymentNo", "PAY-ANY"))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/api/admin/payment/PAY-ANY/review").session(buyerSession)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"remark\":\"test\"}"))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/admin/payment/summary").session(buyerSession))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/admin/payment/export").session(buyerSession))
                .andExpect(status().isForbidden());
    }

    @Test
    void adminCanFilterAbnormalPaymentAndReviewIt() throws Exception {
        User buyer = createUser("ops-abnormal");
        User admin = createAdmin("ops-admin");
        Long orderId = createOrder(buyer, "ops-abnormal-order-01");
        String paymentNo = createPayment(buyer, orderId, "ops-abnormal-pay-0001");
        jdbcTemplate.update("UPDATE payment SET status = 3, channel_trade_no = 'TRADE-OPS-0001'"
                + " WHERE payment_no = ?", paymentNo);
        insertNotifyLog(paymentNo, "DUPLICATE_PAYMENT");
        MockHttpSession adminSession = sessionFor(admin);

        mockMvc.perform(get("/api/admin/payment/list").session(adminSession)
                        .param("status", "3").param("keyword", paymentNo))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(1))
                .andExpect(jsonPath("$.data[0].paymentNo").value(paymentNo))
                .andExpect(jsonPath("$.data[0].orderId").value(orderId))
                .andExpect(jsonPath("$.data[0].statusText").value("异常待处理"))
                .andExpect(jsonPath("$.data[0].reviewStatus").value(0));

        mockMvc.perform(get("/api/admin/payment/detail").session(adminSession)
                        .param("paymentNo", paymentNo))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.payment.paymentNo").value(paymentNo))
                .andExpect(jsonPath("$.data.notifyLogs.length()").value(1))
                .andExpect(jsonPath("$.data.notifyLogs[0].processResult").value("DUPLICATE_PAYMENT"));

        mockMvc.perform(post("/api/admin/payment/{paymentNo}/review", paymentNo).session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"remark\":\"已通过渠道完成退款\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.reviewStatus").value(1))
                .andExpect(jsonPath("$.data.reviewRemark").value("已通过渠道完成退款"))
                .andExpect(jsonPath("$.data.reviewedBy").value(admin.getId()));

        mockMvc.perform(post("/api/admin/payment/{paymentNo}/review", paymentNo).session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"remark\":\"重复处理\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("PAYMENT_ALREADY_REVIEWED"));
    }

    @Test
    void reviewRejectsNonAbnormalPayment() throws Exception {
        User buyer = createUser("ops-pending");
        User admin = createAdmin("ops-admin2");
        Long orderId = createOrder(buyer, "ops-pending-order-001");
        String paymentNo = createPayment(buyer, orderId, "ops-pending-pay-00001");

        mockMvc.perform(post("/api/admin/payment/{paymentNo}/review", paymentNo).session(sessionFor(admin))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"remark\":\"不应允许\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("PAYMENT_NOT_ABNORMAL"));
    }

    @Test
    void summaryAggregatesPaidRefundedAndAbnormal() throws Exception {
        User buyer = createUser("ops-summary");
        User admin = createAdmin("ops-admin3");
        Long order1 = createOrder(buyer, "ops-summary-order-0001");
        String payment1 = createPayment(buyer, order1, "ops-summary-pay-000001");
        Long order2 = createOrder(buyer, "ops-summary-order-0002");
        String payment2 = createPayment(buyer, order2, "ops-summary-pay-000002");
        Long order3 = createOrder(buyer, "ops-summary-order-0003");
        String payment3 = createPayment(buyer, order3, "ops-summary-pay-000003");

        jdbcTemplate.update("UPDATE payment SET status = 1, paid_time = CURRENT_TIMESTAMP"
                + " WHERE payment_no = ?", payment1);
        jdbcTemplate.update("UPDATE payment SET status = 4, paid_time = CURRENT_TIMESTAMP"
                + " WHERE payment_no = ?", payment2);
        jdbcTemplate.update("INSERT INTO refund (refund_no, payment_id, payment_no, order_id, user_id, provider,"
                        + " amount, status, reason, apply_time, finish_time, create_time, update_time)"
                        + " SELECT 'REF-OPS-0001', id, payment_no, order_id, user_id, provider, 100.00, 2,"
                        + " '对账测试', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP"
                        + " FROM payment WHERE payment_no = ?", payment2);
        jdbcTemplate.update("UPDATE payment SET status = 3 WHERE payment_no = ?", payment3);

        MvcResult result = mockMvc.perform(get("/api/admin/payment/summary").session(sessionFor(admin)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.paidCount").value(2))
                .andExpect(jsonPath("$.data.refundedCount").value(1))
                .andExpect(jsonPath("$.data.abnormalCount").value(1))
                .andExpect(jsonPath("$.data.pendingReviewCount").value(1))
                .andExpect(jsonPath("$.data.providers.length()").value(1))
                .andReturn();
        JsonNode data = objectMapper.readTree(result.getResponse().getContentAsString()).path("data");
        assertThat(data.path("paidAmount").decimalValue()).isEqualByComparingTo(new BigDecimal("15998.00"));
        assertThat(data.path("refundedAmount").decimalValue()).isEqualByComparingTo(new BigDecimal("100.00"));
    }

    @Test
    void exportCsvContainsFilteredPayments() throws Exception {
        User buyer = createUser("ops-export");
        User admin = createAdmin("ops-admin4");
        Long orderId = createOrder(buyer, "ops-export-order-0001");
        String paymentNo = createPayment(buyer, orderId, "ops-export-pay-000001");
        jdbcTemplate.update("UPDATE payment SET status = 3 WHERE payment_no = ?", paymentNo);

        MvcResult result = mockMvc.perform(get("/api/admin/payment/export").session(sessionFor(admin))
                        .param("status", "3"))
                .andExpect(status().isOk())
                .andReturn();
        assertThat(result.getResponse().getContentType()).startsWith("text/csv");
        String csv = result.getResponse().getContentAsString();
        assertThat(csv).contains("支付单号,订单号");
        assertThat(csv).contains(paymentNo);
        assertThat(csv).contains("异常待处理");
    }

    private void insertNotifyLog(String paymentNo, String processResult) {
        PaymentNotifyLog log = new PaymentNotifyLog();
        log.setPaymentNo(paymentNo);
        log.setChannelTradeNo("TRADE-OPS-0001");
        log.setTradeStatus("TRADE_SUCCESS");
        log.setTotalAmount("7999.00");
        log.setSignVerified(1);
        log.setProcessResult(processResult);
        log.setRawParams("provider=MOCK;eventType=PAYMENT");
        paymentNotifyLogMapper.insert(log);
    }

    private String createPayment(User user, Long orderId, String key) {
        PaymentCreateRequest request = new PaymentCreateRequest();
        request.setOrderId(orderId);
        request.setIdempotencyKey(key);
        PaymentView view = paymentService.create(user.getId(), request, urls());
        return view.getPaymentNo();
    }

    private PaymentUrls urls() {
        return new PaymentUrls("http://localhost/ecommerce/api/payment/notify",
                "http://localhost/ecommerce/api/payment/return", "/ecommerce",
                "http://localhost:8080", "127.0.0.1");
    }

    private Long createOrder(User user, String key) {
        cartService.addToCart(user.getId(), 1L, 1);
        Long cartId = jdbcTemplate.queryForObject(
                "SELECT id FROM cart WHERE user_id = ? AND product_id = 1", Long.class, user.getId());
        CreateOrderRequest request = new CreateOrderRequest();
        request.setCartIds(Collections.singletonList(cartId));
        request.setRecipientName("Ops User");
        request.setRecipientPhone("13800000000");
        request.setRecipientAddress("Ops Address");
        request.setIdempotencyKey(key);
        return orderService.createFromCart(user.getId(), request).getOrderId();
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
