package com.example.ecommerce;

import com.example.ecommerce.common.CurrentUser;
import com.example.ecommerce.dto.PaymentNotifyResult;
import com.example.ecommerce.entity.User;
import com.example.ecommerce.mapper.UserMapper;
import com.example.ecommerce.payment.ChannelNotification;
import com.example.ecommerce.payment.MockPaymentGateway;
import com.example.ecommerce.payment.PaymentGateway;
import com.example.ecommerce.payment.PaymentGatewayRegistry;
import com.example.ecommerce.payment.PaymentNotification;
import com.example.ecommerce.payment.PaymentQueryResult;
import com.example.ecommerce.payment.WechatPaymentGateway;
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

import java.math.BigDecimal;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** 直接以已验签解密事件验证多渠道业务落账，不依赖真实商户网络。 */
@SpringBootTest
@AutoConfigureMockMvc
class MultiChannelPaymentIntegrationTest {
    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private JdbcTemplate jdbcTemplate;
    @Autowired private UserService userService;
    @Autowired private UserMapper userMapper;
    @Autowired private PaymentService paymentService;
    @Autowired private PaymentGatewayRegistry registry;
    private PaymentGatewayRegistry originalRegistry;

    @BeforeEach
    void clean() {
        originalRegistry = readRegistry();
        jdbcTemplate.execute("TRUNCATE TABLE refund, payment_notify_log, payment, order_item, \"order\", cart, \"user\""
                + " RESTART IDENTITY CASCADE");
        jdbcTemplate.update("UPDATE product SET stock = 100, status = 1 WHERE id = 1");
    }

    @org.junit.jupiter.api.AfterEach
    void restoreRegistry() {
        injectRegistry(originalRegistry);
    }

    private PaymentGatewayRegistry readRegistry() {
        try {
            Object target = paymentService;
            if (org.springframework.aop.support.AopUtils.isAopProxy(paymentService)) {
                target = ((org.springframework.aop.framework.Advised) paymentService).getTargetSource().getTarget();
            }
            return (PaymentGatewayRegistry) findField(target.getClass(), "gatewayRegistry").get(target);
        } catch (Exception ex) {
            throw new IllegalStateException(ex);
        }
    }

    private java.lang.reflect.Field findField(Class<?> type, String name) throws NoSuchFieldException {
        Class<?> current = type;
        while (current != null) {
            try {
                java.lang.reflect.Field field = current.getDeclaredField(name);
                field.setAccessible(true);
                return field;
            } catch (NoSuchFieldException ignored) {
                current = current.getSuperclass();
            }
        }
        throw new NoSuchFieldException(name);
    }

    @Test
    void wechatEventAdvancesOnlyMatchingWechatPayment() throws Exception {
        PaymentGateway wechat = new FakeRoutedGateway("WECHAT", "wx_app", "wx_mch");
        PaymentGateway douyin = new FakeRoutedGateway("DOUYIN", "dy_app", "dy_mch");
        registry = new PaymentGatewayRegistry(java.util.Arrays.asList(wechat, douyin).stream()
                .collect(java.util.stream.Collectors.toMap(PaymentGateway::provider, g -> g)), "WECHAT");
        injectRegistry(registry);

        User buyer = createUser("multi-wechat");
        MockHttpSession session = sessionFor(buyer);
        Long orderId = createOrder(session, buyer.getId());
        String paymentNo = insertPayment(orderId, buyer.getId(), "WECHAT", "7999.00");

        ChannelNotification event = ChannelNotification.payment(paymentNo, "wx_app", "wx_mch",
                "420001", "SUCCESS", "7999.00", "EVT_WX_1");
        PaymentNotification notification = new TestPaymentNotification("WECHAT", event);
        assertThat(paymentService.handleNotification(notification).isRetryable()).isFalse();
        assertPaid(orderId, paymentNo, "420001");
    }

    @Test
    void providerMismatchDoesNotAdvancePayment() throws Exception {
        PaymentGateway wechat = new FakeRoutedGateway("WECHAT", "wx_app", "wx_mch");
        PaymentGateway douyin = new FakeRoutedGateway("DOUYIN", "dy_app", "dy_mch");
        registry = new PaymentGatewayRegistry(java.util.Arrays.asList(wechat, douyin).stream()
                .collect(java.util.stream.Collectors.toMap(PaymentGateway::provider, g -> g)), "WECHAT");
        injectRegistry(registry);

        User buyer = createUser("multi-mismatch");
        MockHttpSession session = sessionFor(buyer);
        Long orderId = createOrder(session, buyer.getId());
        String paymentNo = insertPayment(orderId, buyer.getId(), "DOUYIN", "7999.00");

        ChannelNotification event = ChannelNotification.payment(paymentNo, "wx_app", "wx_mch",
                "420002", "SUCCESS", "7999.00", "EVT_WX_2");
        assertThat(paymentService.handleNotification(new TestPaymentNotification("WECHAT", event))
                .isRejected()).isTrue();
        assertThat(count("SELECT COUNT(*) FROM payment WHERE status = 0")).isEqualTo(1);
        assertThat(count("SELECT COUNT(*) FROM \"order\" WHERE status = 0")).isEqualTo(1);
    }

    @Test
    void lateSuccessOnAnotherPaymentOfSameOrderIsMarkedAbnormal() throws Exception {
        PaymentGateway wechat = new FakeRoutedGateway("WECHAT", "wx_app", "wx_mch");
        injectRegistry(new PaymentGatewayRegistry(
                Collections.<String, PaymentGateway>singletonMap("WECHAT", wechat), "WECHAT"));

        User buyer = createUser("multi-duplicate");
        MockHttpSession session = sessionFor(buyer);
        Long orderId = createOrder(session, buyer.getId());
        String firstPayment = insertPayment(orderId, buyer.getId(), "WECHAT", "7999.00");
        String secondPayment = insertPayment(orderId, buyer.getId(), "WECHAT", "7999.00");

        ChannelNotification secondPaid = ChannelNotification.payment(secondPayment, "wx_app", "wx_mch",
                "420010", "SUCCESS", "7999.00", "EVT_WX_10");
        assertThat(paymentService.handleNotification(new TestPaymentNotification("WECHAT", secondPaid))
                .isRetryable()).isFalse();

        // 第二笔支付成功后，第一笔晚到的成功通知不能把回调打成无限失败，也不能再改订单状态。
        ChannelNotification latePaid = ChannelNotification.payment(firstPayment, "wx_app", "wx_mch",
                "420011", "SUCCESS", "7999.00", "EVT_WX_11");
        assertThat(paymentService.handleNotification(new TestPaymentNotification("WECHAT", latePaid))
                .isRetryable()).isFalse();

        assertThat(jdbcTemplate.queryForObject("SELECT status FROM payment WHERE payment_no = ?",
                Integer.class, firstPayment)).isEqualTo(3);
        assertThat(jdbcTemplate.queryForObject("SELECT channel_trade_no FROM payment WHERE payment_no = ?",
                String.class, firstPayment)).isEqualTo("420011");
        assertThat(jdbcTemplate.queryForObject("SELECT status FROM \"order\" WHERE id = ?",
                Integer.class, orderId)).isEqualTo(1);
        assertThat(count("SELECT COUNT(*) FROM payment WHERE order_id = " + orderId + " AND status = 1"))
                .isEqualTo(1);
    }

    @Test
    void idempotentRetryWithoutProviderKeepsOriginalChannelWhenDefaultChanged() throws Exception {
        Map<String, PaymentGateway> gateways = new LinkedHashMap<>();
        gateways.put("MOCK", new MockPaymentGateway());
        gateways.put("ALIPAY", new FakeRoutedGateway("ALIPAY", "ali_app", null));
        injectRegistry(new PaymentGatewayRegistry(gateways, "ALIPAY"));

        User buyer = createUser("multi-idem");
        MockHttpSession session = sessionFor(buyer);
        Long orderId = createOrder(session, buyer.getId());
        String paymentNo = "PAYMULTIIDEM" + System.currentTimeMillis();
        jdbcTemplate.update("INSERT INTO payment (payment_no, order_id, user_id, provider, amount, status,"
                        + " idempotency_key, expire_time, create_time, update_time)"
                        + " VALUES (?, ?, ?, 'MOCK', ?, 0, 'idem-retry-mock-0001',"
                        + " CURRENT_TIMESTAMP + INTERVAL '30 minutes', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)",
                paymentNo, orderId, buyer.getId(), new BigDecimal("7999.00"));

        // 客户端重试时不带 provider，即使默认渠道已变为 ALIPAY，也应返回原 MOCK 支付单。
        mockMvc.perform(post("/api/payment/create").session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"orderId\":" + orderId + ",\"idempotencyKey\":\"idem-retry-mock-0001\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.paymentNo").value(paymentNo))
                .andExpect(jsonPath("$.data.provider").value("MOCK"));
    }

    @Test
    void unsignedReturnTriggersServerSideQueryForWechat() throws Exception {
        FakeRoutedGateway wechat = new FakeRoutedGateway("WECHAT", "wx_app", "wx_mch");
        wechat.queryResult = new PaymentQueryResult("420020", "SUCCESS", "7999.00",
                null, "wx_app", "wx_mch");
        injectRegistry(new PaymentGatewayRegistry(
                Collections.<String, PaymentGateway>singletonMap("WECHAT", wechat), "WECHAT"));

        User buyer = createUser("multi-return");
        MockHttpSession session = sessionFor(buyer);
        Long orderId = createOrder(session, buyer.getId());
        String paymentNo = insertPayment(orderId, buyer.getId(), "WECHAT", "7999.00");

        mockMvc.perform(get("/api/payment/return").param("paymentNo", paymentNo))
                .andExpect(status().is3xxRedirection());

        assertThat(jdbcTemplate.queryForObject("SELECT status FROM payment WHERE payment_no = ?",
                Integer.class, paymentNo)).isEqualTo(1);
        assertThat(jdbcTemplate.queryForObject("SELECT status FROM \"order\" WHERE id = ?",
                Integer.class, orderId)).isEqualTo(1);
    }

    @Test
    void wechatNotifyEndpointRejectsDisabledChannelWithoutServerError() throws Exception {
        // 路径未声明 {provider} 变量时也必须能正确绑定渠道，不能返回 500。
        mockMvc.perform(post("/api/payment/notify/wechat")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void wechatRefundNotificationWithoutAppIdIsAccepted() throws Exception {
        FakeRoutedGateway wechat = new FakeRoutedGateway("WECHAT", "wx_app", "wx_mch");
        injectRegistry(new PaymentGatewayRegistry(
                Collections.<String, PaymentGateway>singletonMap("WECHAT", wechat), "WECHAT"));

        User buyer = createUser("multi-refund-noappid");
        MockHttpSession session = sessionFor(buyer);
        Long orderId = createOrder(session, buyer.getId());
        String paymentNo = insertPayment(orderId, buyer.getId(), "WECHAT", "7999.00");
        jdbcTemplate.update("UPDATE payment SET status = 1, channel_trade_no = '420030'"
                + " WHERE payment_no = ?", paymentNo);
        jdbcTemplate.update("UPDATE \"order\" SET status = 1 WHERE id = ?", orderId);

        Long paymentId = jdbcTemplate.queryForObject(
                "SELECT id FROM payment WHERE payment_no = ?", Long.class, paymentNo);
        String refundNo = "REFMULTI" + System.currentTimeMillis();
        jdbcTemplate.update("INSERT INTO refund (refund_no, payment_id, payment_no, order_id, user_id,"
                        + " provider, amount, status, reason, apply_time, create_time, update_time)"
                        + " VALUES (?, ?, ?, ?, ?, 'WECHAT', ?, 1, '测试', CURRENT_TIMESTAMP,"
                        + " CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)",
                refundNo, paymentId, paymentNo, orderId, buyer.getId(), new BigDecimal("100.00"));

        // 微信 V3 退款通知不携带 appid，不能因此拒绝合法退款。
        ChannelNotification event = ChannelNotification.refund(paymentNo, refundNo, null, "wx_mch",
                "420030", "50300001", "SUCCESS", "100.00", "EVT_REF_NO_APPID");
        PaymentNotifyResult result = paymentService.handleNotification(
                new TestPaymentNotification("WECHAT", event));

        assertThat(result.isRetryable()).isFalse();
        assertThat(result.isRejected()).isFalse();
        assertThat(jdbcTemplate.queryForObject("SELECT status FROM refund WHERE refund_no = ?",
                Integer.class, refundNo)).isEqualTo(2);
    }

    private void injectRegistry(PaymentGatewayRegistry replacement) {
        try {
            Object target = paymentService;
            if (org.springframework.aop.support.AopUtils.isAopProxy(paymentService)) {
                target = ((org.springframework.aop.framework.Advised) paymentService).getTargetSource().getTarget();
            }
            findField(target.getClass(), "gatewayRegistry").set(target, replacement);
        } catch (Exception ex) {
            throw new IllegalStateException(ex);
        }
    }

    private void assertPaid(Long orderId, String paymentNo, String tradeNo) {
        assertThat(jdbcTemplate.queryForObject("SELECT status FROM payment WHERE payment_no = ?",
                Integer.class, paymentNo)).isEqualTo(1);
        assertThat(jdbcTemplate.queryForObject("SELECT channel_trade_no FROM payment WHERE payment_no = ?",
                String.class, paymentNo)).isEqualTo(tradeNo);
        assertThat(jdbcTemplate.queryForObject("SELECT status FROM \"order\" WHERE id = ?",
                Integer.class, orderId)).isEqualTo(1);
        assertThat(jdbcTemplate.queryForObject("SELECT stock FROM product WHERE id = 1",
                Integer.class)).isEqualTo(99);
    }

    private String insertPayment(Long orderId, Long userId, String provider, String amount) {
        String paymentNo = "PAYMULTI" + System.currentTimeMillis() + (int) (Math.random() * 10000);
        jdbcTemplate.update("INSERT INTO payment (payment_no, order_id, user_id, provider, amount, status,"
                        + " idempotency_key, expire_time, create_time, update_time)"
                        + " VALUES (?, ?, ?, ?, ?, 0, ?, CURRENT_TIMESTAMP + INTERVAL '30 minutes',"
                        + " CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)",
                paymentNo, orderId, userId, provider, new BigDecimal(amount),
                "idem-" + paymentNo);
        return paymentNo;
    }

    private Long createOrder(MockHttpSession session, Long userId) throws Exception {
        mockMvc.perform(post("/api/cart/add").session(session).param("productId", "1").param("quantity", "1"))
                .andExpect(status().isOk());
        Long cartId = jdbcTemplate.queryForObject("SELECT id FROM cart WHERE user_id = ?", Long.class, userId);
        java.util.Map<String, Object> orderPayload = new java.util.HashMap<>();
        orderPayload.put("cartIds", Collections.singletonList(cartId));
        orderPayload.put("recipientName", "测试用户");
        orderPayload.put("recipientPhone", "13800000000");
        orderPayload.put("recipientAddress", "测试地址");
        orderPayload.put("idempotencyKey", "order-" + System.nanoTime());
        String payload = objectMapper.writeValueAsString(orderPayload);
        String response = mockMvc.perform(post("/api/order/create").session(session)
                        .contentType("application/json").content(payload))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(response).path("data").path("orderId").asLong();
    }

    private User createUser(String username) {
        User user = new User();
        user.setUsername(username);
        user.setPassword("Secret123");
        user.setEmail(username + "@example.com");
        user.setPhone("13800000000");
        user.setAddress("测试地址");
        userService.register(user);
        return userMapper.findByUsername(username);
    }

    private MockHttpSession sessionFor(User user) {
        MockHttpSession session = new MockHttpSession();
        session.setAttribute(CurrentUser.SESSION_KEY, user);
        return session;
    }

    private int count(String sql) {
        Integer value = jdbcTemplate.queryForObject(sql, Integer.class);
        return value == null ? 0 : value;
    }

    private static final class TestPaymentNotification extends PaymentNotification {
        private final ChannelNotification event;

        TestPaymentNotification(String provider, ChannelNotification event) {
            super(provider, "", Collections.emptyMap(), Collections.emptyMap());
            this.event = event;
        }
    }

    private static final class FakeRoutedGateway implements PaymentGateway {
        private final String provider;
        private final String appId;
        private final String mchId;
        private ChannelNotification lastEvent;
        private PaymentQueryResult queryResult;

        FakeRoutedGateway(String provider, String appId, String mchId) {
            this.provider = provider;
            this.appId = appId;
            this.mchId = mchId;
        }

        @Override public String provider() { return provider; }
        @Override public String appId() { return appId; }
        @Override public String mchId() { return mchId; }
        @Override public com.example.ecommerce.payment.PaymentLaunchResult launch(
                com.example.ecommerce.payment.PaymentLaunchCommand command) {
            throw new UnsupportedOperationException();
        }
        @Override public PaymentQueryResult query(String paymentNo) {
            if (queryResult == null) {
                throw new UnsupportedOperationException();
            }
            return queryResult;
        }
        @Override public com.example.ecommerce.payment.RefundResult refund(
                com.example.ecommerce.payment.RefundCommand command) {
            throw new UnsupportedOperationException();
        }
        @Override public com.example.ecommerce.payment.RefundQueryResult queryRefund(
                String paymentNo, String refundNo) {
            throw new UnsupportedOperationException();
        }
        @Override public ChannelNotification parseNotification(PaymentNotification notification) {
            if (notification instanceof TestPaymentNotification) {
                return ((TestPaymentNotification) notification).event;
            }
            throw new IllegalArgumentException("unsupported");
        }
    }
}
