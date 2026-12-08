package com.example.ecommerce;

import com.example.ecommerce.common.CurrentUser;
import com.example.ecommerce.entity.User;
import com.example.ecommerce.mapper.UserMapper;
import com.example.ecommerce.payment.MockPaymentGateway;
import com.example.ecommerce.payment.PaymentGateway;
import com.example.ecommerce.service.PaymentService;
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
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;

import java.math.BigDecimal;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class PaymentIntegrationTest {
    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private JdbcTemplate jdbcTemplate;
    @Autowired private UserService userService;
    @Autowired private UserMapper userMapper;
    @Autowired private PaymentGateway paymentGateway;
    @Autowired private PaymentService paymentService;

    @BeforeEach
    void cleanDatabase() {
        jdbcTemplate.execute("TRUNCATE TABLE payment_notify_log, payment, order_item, \"order\", cart, \"user\""
                + " RESTART IDENTITY CASCADE");
        jdbcTemplate.update("DELETE FROM product WHERE id > 8");
        jdbcTemplate.update("UPDATE product SET stock = 100, status = 1 WHERE id = 1");
    }

    @Test
    void paymentCreationUsesOrderAmountAndIsIdempotentAndOwned() throws Exception {
        User buyer = createUser("pay-buyer");
        User other = createUser("pay-other");
        MockHttpSession session = sessionFor(buyer);
        Long orderId = createOrder(session, buyer.getId(), "idem-pay-create-00001");

        String response = mockMvc.perform(post("/api/payment/create").session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(paymentPayload(orderId, "idem-pay-create-00002")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.paymentNo").isString())
                .andExpect(jsonPath("$.data.payUrl").isString())
                .andExpect(jsonPath("$.data.status").value(0))
                .andReturn().getResponse().getContentAsString();
        String paymentNo = objectMapper.readTree(response).path("data").path("paymentNo").asText();

        BigDecimal amount = jdbcTemplate.queryForObject(
                "SELECT amount FROM payment WHERE payment_no = ?", BigDecimal.class, paymentNo);
        BigDecimal orderAmount = jdbcTemplate.queryForObject(
                "SELECT total_amount FROM \"order\" WHERE id = ?", BigDecimal.class, orderId);
        assertThat(amount).isEqualByComparingTo(orderAmount);

        String repeat = mockMvc.perform(post("/api/payment/create").session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(paymentPayload(orderId, "idem-pay-create-00002")))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        assertThat(objectMapper.readTree(repeat).path("data").path("paymentNo").asText()).isEqualTo(paymentNo);
        assertThat(count("SELECT COUNT(*) FROM payment")).isEqualTo(1);

        mockMvc.perform(post("/api/payment/create").session(sessionFor(other))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(paymentPayload(orderId, "idem-pay-create-00003")))
                .andExpect(status().isNotFound());
    }

    @Test
    void anonymousCallbackIsReachableWhilePaymentCreationRequiresLogin() throws Exception {
        User buyer = createUser("pay-anon");
        MockHttpSession session = sessionFor(buyer);
        Long orderId = createOrder(session, buyer.getId(), "idem-pay-anon-0000001");
        String paymentNo = createPayment(session, orderId, "idem-pay-anon-0000002");

        mockMvc.perform(post("/api/payment/create")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(paymentPayload(orderId, "idem-pay-anon-0000003")))
                .andExpect(status().isUnauthorized());

        // 回调接口匿名可达：签名非法时返回 400，而不是 401
        Map<String, String> forged = new HashMap<>();
        forged.put("out_trade_no", paymentNo);
        forged.put("trade_no", "FORGED");
        forged.put("trade_status", "TRADE_SUCCESS");
        forged.put("total_amount", "7999.00");
        forged.put("app_id", paymentGateway.appId());
        forged.put("sign", "not-a-valid-signature");
        forged.put("sign_type", "RSA2");
        postNotify(forged)
                .andExpect(status().isBadRequest())
                .andExpect(result -> assertThat(result.getResponse().getContentAsString()).isEqualTo("failure"));
        assertThat(count("SELECT COUNT(*) FROM payment WHERE status = 1")).isZero();
        assertThat(count("SELECT COUNT(*) FROM payment_notify_log WHERE process_result = 'SIGN_INVALID'"))
                .isEqualTo(1);
    }

    @Test
    void signedCallbackAdvancesOrderAndRepeatedCallbacksAreIdempotent() throws Exception {
        User buyer = createUser("pay-success");
        MockHttpSession session = sessionFor(buyer);
        Long orderId = createOrder(session, buyer.getId(), "idem-pay-success-00001");
        String paymentNo = createPayment(session, orderId, "idem-pay-success-00002");

        Map<String, String> notify = successNotify(paymentNo, "7999.00", "MOCKTRADE0001");
        for (int i = 0; i < 3; i++) {
            postNotify(notify)
                    .andExpect(status().isOk())
                    .andExpect(result -> assertThat(result.getResponse().getContentAsString()).isEqualTo("success"));
        }

        assertThat(count("SELECT COUNT(*) FROM payment WHERE status = 1")).isEqualTo(1);
        assertThat(count("SELECT COUNT(*) FROM \"order\" WHERE id = " + orderId + " AND status = 1")).isEqualTo(1);
        assertThat(count("SELECT COUNT(*) FROM payment_notify_log WHERE process_result = 'SUCCESS'")).isEqualTo(1);
        assertThat(count("SELECT COUNT(*) FROM payment_notify_log WHERE process_result = 'IDEMPOTENT'")).isEqualTo(2);

        // 支付后不可取消
        mockMvc.perform(put("/api/order/{id}/status", orderId).session(session).param("action", "CANCEL"))
                .andExpect(status().isConflict());
    }

    @Test
    void callbackWithMismatchedAmountIsRejected() throws Exception {
        User buyer = createUser("pay-amount");
        MockHttpSession session = sessionFor(buyer);
        Long orderId = createOrder(session, buyer.getId(), "idem-pay-amount-000001");
        String paymentNo = createPayment(session, orderId, "idem-pay-amount-000002");

        postNotify(successNotify(paymentNo, "0.01", "MOCKTRADE0002"))
                .andExpect(status().isOk())
                .andExpect(result -> assertThat(result.getResponse().getContentAsString()).isEqualTo("failure"));

        assertThat(count("SELECT COUNT(*) FROM \"order\" WHERE id = " + orderId + " AND status = 0")).isEqualTo(1);
        assertThat(count("SELECT COUNT(*) FROM payment WHERE payment_no = '" + paymentNo + "' AND status = 3"))
                .isEqualTo(1);
        assertThat(count("SELECT COUNT(*) FROM payment_notify_log WHERE process_result = 'AMOUNT_MISMATCH'"))
                .isEqualTo(1);
    }

    @Test
    void callbackAfterCancellationIsRecordedWithoutAdvancingOrder() throws Exception {
        User buyer = createUser("pay-cancel");
        MockHttpSession session = sessionFor(buyer);
        Long orderId = createOrder(session, buyer.getId(), "idem-pay-cancel-000001");
        String paymentNo = createPayment(session, orderId, "idem-pay-cancel-000002");

        mockMvc.perform(put("/api/order/{id}/status", orderId).session(session).param("action", "CANCEL"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value(4));
        assertThat(count("SELECT COUNT(*) FROM payment WHERE payment_no = '" + paymentNo + "' AND status = 2"))
                .isEqualTo(1);

        postNotify(successNotify(paymentNo, "7999.00", "MOCKTRADE0003"))
                .andExpect(status().isOk())
                .andExpect(result -> assertThat(result.getResponse().getContentAsString()).isEqualTo("success"));

        assertThat(count("SELECT COUNT(*) FROM \"order\" WHERE id = " + orderId + " AND status = 4")).isEqualTo(1);
        assertThat(count("SELECT COUNT(*) FROM payment WHERE payment_no = '" + paymentNo + "' AND status = 3"))
                .isEqualTo(1);
        assertThat(count("SELECT COUNT(*) FROM payment_notify_log WHERE process_result = 'ORDER_CANCELLED'"))
                .isEqualTo(1);
    }

    @Test
    void paymentCannotBeCreatedOrQueriedByAnotherUser() throws Exception {
        User owner = createUser("pay-owner");
        User other = createUser("pay-intruder");
        MockHttpSession ownerSession = sessionFor(owner);
        MockHttpSession otherSession = sessionFor(other);
        Long orderId = createOrder(ownerSession, owner.getId(), "idem-pay-owner-0000001");
        String paymentNo = createPayment(ownerSession, orderId, "idem-pay-owner-0000002");

        mockMvc.perform(get("/api/payment/detail").session(otherSession).param("paymentNo", paymentNo))
                .andExpect(status().isNotFound());
        mockMvc.perform(post("/api/payment/sync").session(otherSession).param("paymentNo", paymentNo))
                .andExpect(status().isNotFound());
        mockMvc.perform(post("/api/payment/mock/confirm").session(otherSession).param("paymentNo", paymentNo))
                .andExpect(status().isNotFound());
        mockMvc.perform(get("/api/payment/cashier/{paymentNo}", paymentNo).session(otherSession))
                .andExpect(status().isNotFound());
    }

    @Test
    void manualSyncUsesGatewayQueryAsFallback() throws Exception {
        User buyer = createUser("pay-sync");
        MockHttpSession session = sessionFor(buyer);
        Long orderId = createOrder(session, buyer.getId(), "idem-pay-sync-00000001");
        String paymentNo = createPayment(session, orderId, "idem-pay-sync-00000002");

        // 渠道仍为待支付：同步不应推进订单
        mockMvc.perform(post("/api/payment/sync").session(session).param("paymentNo", paymentNo))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value(0));
        assertThat(count("SELECT COUNT(*) FROM \"order\" WHERE id = " + orderId + " AND status = 0")).isEqualTo(1);

        // 渠道已支付但回调未到达：同步兜底推进订单
        ((MockPaymentGateway) paymentGateway).markPaid(paymentNo, "MOCKTRADE0004", "7999.00");
        mockMvc.perform(post("/api/payment/sync").session(session).param("paymentNo", paymentNo))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value(1));
        assertThat(count("SELECT COUNT(*) FROM \"order\" WHERE id = " + orderId + " AND status = 1")).isEqualTo(1);
    }

    @Test
    void concurrentCallbacksProduceSingleSuccessfulPayment() throws Exception {
        User buyer = createUser("pay-concurrent");
        MockHttpSession session = sessionFor(buyer);
        Long orderId = createOrder(session, buyer.getId(), "idem-pay-concurrent-001");
        String paymentNo = createPayment(session, orderId, "idem-pay-concurrent-002");
        Map<String, String> notify = successNotify(paymentNo, "7999.00", "MOCKTRADE0005");

        int threads = 2;
        ExecutorService executor = Executors.newFixedThreadPool(threads);
        CountDownLatch ready = new CountDownLatch(threads);
        CountDownLatch start = new CountDownLatch(1);
        CountDownLatch done = new CountDownLatch(threads);
        List<String> replies = Collections.synchronizedList(new java.util.ArrayList<>());
        for (int i = 0; i < threads; i++) {
            executor.submit(() -> {
                ready.countDown();
                try {
                    start.await();
                    replies.add(paymentService.handleNotification(
                            com.example.ecommerce.payment.PaymentNotification.form("MOCK",
                                    new HashMap<>(notify))).getReply());
                } catch (Exception ex) {
                    replies.add("error:" + ex.getMessage());
                } finally {
                    done.countDown();
                }
            });
        }
        ready.await(5, TimeUnit.SECONDS);
        start.countDown();
        assertThat(done.await(15, TimeUnit.SECONDS)).isTrue();
        executor.shutdownNow();

        assertThat(replies).hasSize(2).containsOnly("success");
        assertThat(count("SELECT COUNT(*) FROM payment WHERE status = 1")).isEqualTo(1);
        assertThat(count("SELECT COUNT(*) FROM \"order\" WHERE id = " + orderId + " AND status = 1")).isEqualTo(1);
    }

    @Test
    void channelSelectionIsValidatedAndDoesNotSilentlySwitchProvider() throws Exception {
        User buyer = createUser("pay-channel");
        MockHttpSession session = sessionFor(buyer);
        Long orderId = createOrder(session, buyer.getId(), "idem-pay-channel-00001");

        mockMvc.perform(get("/api/payment/channels"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].provider").value("MOCK"))
                .andExpect(jsonPath("$.data[0].displayName").isString())
                .andExpect(jsonPath("$.data[0].defaultChannel").value(true))
                .andExpect(jsonPath("$.data[0].privateKey").doesNotExist())
                .andExpect(jsonPath("$.data[0].apiV3Key").doesNotExist());

        String defaultResponse = mockMvc.perform(post("/api/payment/create").session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(paymentPayload(orderId, "idem-pay-channel-00002")))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        String paymentNo = objectMapper.readTree(defaultResponse).path("data").path("paymentNo").asText();
        assertThat(jdbcTemplate.queryForObject("SELECT provider FROM payment WHERE payment_no = ?",
                String.class, paymentNo)).isEqualTo("MOCK");

        // 同一订单的未过期支付单不能换渠道。
        mockMvc.perform(post("/api/payment/create").session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(paymentPayload(orderId, "idem-pay-channel-00003", "ALIPAY")))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("PAYMENT_CHANNEL_MISMATCH"));

        // 同一幂等键也不能换渠道，即使订单已经不可支付也优先返回幂等冲突。
        mockMvc.perform(post("/api/payment/create").session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(paymentPayload(orderId, "idem-pay-channel-00002", "ALIPAY")))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("PAYMENT_IDEMPOTENCY_CONFLICT"));

        Long secondOrderId = createOrder(session, buyer.getId(), "idem-pay-channel-00004");
        mockMvc.perform(post("/api/payment/create").session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(paymentPayload(secondOrderId, "idem-pay-channel-00005", "WECHAT")))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("PAYMENT_CHANNEL_DISABLED"));

        mockMvc.perform(post("/api/payment/create").session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(paymentPayload(secondOrderId, "idem-pay-channel-00006", "UNKNOWN")))
                .andExpect(status().isConflict());
    }

    @Test
    void buyerCanNoLongerPayThroughOrderStatusApi() throws Exception {
        User buyer = createUser("pay-legacy");
        MockHttpSession session = sessionFor(buyer);
        Long orderId = createOrder(session, buyer.getId(), "idem-pay-legacy-0000001");

        mockMvc.perform(put("/api/order/{id}/status", orderId).session(session).param("action", "PAY"))
                .andExpect(status().isBadRequest());
        assertThat(count("SELECT COUNT(*) FROM \"order\" WHERE id = " + orderId + " AND status = 0")).isEqualTo(1);
    }

    private Map<String, String> successNotify(String paymentNo, String amount, String tradeNo) {
        return ((MockPaymentGateway) paymentGateway).buildSuccessNotify(paymentNo, tradeNo, amount);
    }

    private ResultActions postNotify(Map<String, String> params) throws Exception {
        MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
        params.forEach(form::add);
        return mockMvc.perform(post("/api/payment/notify/mock")
                .contentType(MediaType.APPLICATION_FORM_URLENCODED)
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
                        .content(paymentPayload(orderId, key)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.paymentNo").isString())
                .andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(response).path("data").path("paymentNo").asText();
    }

    private String paymentPayload(Long orderId, String key) {
        return paymentPayload(orderId, key, null);
    }

    private String paymentPayload(Long orderId, String key, String provider) {
        String providerField = provider == null ? "" : ",\"provider\":\"" + provider + "\"";
        return "{\"orderId\":" + orderId + ",\"idempotencyKey\":\"" + key + "\"" + providerField + "}";
    }

    private int count(String sql) {
        Integer value = jdbcTemplate.queryForObject(sql, Integer.class);
        return value == null ? 0 : value;
    }
}
