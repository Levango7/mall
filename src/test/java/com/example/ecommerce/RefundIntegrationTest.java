package com.example.ecommerce;

import com.example.ecommerce.common.CurrentUser;
import com.example.ecommerce.entity.User;
import com.example.ecommerce.mapper.UserMapper;
import com.example.ecommerce.payment.ChannelNotification;
import com.example.ecommerce.payment.MockPaymentGateway;
import com.example.ecommerce.payment.PaymentGateway;
import com.example.ecommerce.payment.PaymentGatewayRegistry;
import com.example.ecommerce.payment.PaymentLaunchCommand;
import com.example.ecommerce.payment.PaymentLaunchResult;
import com.example.ecommerce.payment.PaymentNotification;
import com.example.ecommerce.payment.PaymentQueryResult;
import com.example.ecommerce.payment.RefundCommand;
import com.example.ecommerce.payment.RefundQueryResult;
import com.example.ecommerce.payment.RefundResult;
import com.example.ecommerce.service.RefundService;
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

import java.math.BigDecimal;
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
    @Autowired private RefundService refundService;

    @BeforeEach
    void cleanDatabase() {
        // 恢复可能被异常场景测试替换的网关，避免污染后续用例
        new RefundServiceImplAccessor(refundService, paymentGateway);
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
                        .content("{\"orderId\":" + orderId + ",\"amount\":7999.00,\"reason\":\"重复申请\"}"))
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
                        .content("{\"orderId\":" + orderId + ",\"amount\":7999.00,\"reason\":\"未支付\"}"))
                .andExpect(status().isConflict());

        String paymentNo = createPayment(buyerSession, orderId, "idem-refund-unpaid-00002");
        pay(paymentNo, "MOCKTRADEREF0002");

        mockMvc.perform(post("/api/refund/apply").session(sessionFor(other))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"orderId\":" + orderId + ",\"amount\":7999.00,\"reason\":\"越权\"}"))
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
                        .content("{\"orderId\":" + orderId + ",\"amount\":7999.00,\"reason\":\"第二次申请\"}"))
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
        mockMvc.perform(post("/api/payment/notify/mock")
                        .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                        .params(form))
                .andExpect(status().isOk())
                .andExpect(result -> assertThat(result.getResponse().getContentAsString()).isEqualTo("success"));

        assertThat(count("SELECT COUNT(*) FROM payment WHERE payment_no = '" + paymentNo + "' AND status = 4"))
                .isEqualTo(1);
        assertThat(count("SELECT COUNT(*) FROM \"order\" WHERE id = " + orderId + " AND status = 5")).isEqualTo(1);
        assertThat(stock()).isEqualTo(100);
    }

    @Test
    void multiplePartialRefundsOnlyRestoresStockOnFinalFullAmount() throws Exception {
        User buyer = createUser("refund-partial");
        User admin = createAdmin("refund-partial-admin");
        MockHttpSession buyerSession = sessionFor(buyer);
        MockHttpSession adminSession = sessionFor(admin);
        Long orderId = createPaidOrder(buyerSession, buyer.getId(), "idem-refund-partial-0001",
                "MOCKTRADEREFP001");

        String firstNo = applyRefund(buyerSession, orderId, "100.00", "部分退款一");
        mockMvc.perform(post("/api/refund/{refundNo}/approve", firstNo).session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value(2))
                .andExpect(jsonPath("$.data.remainingAmount").value(7899.00));

        assertThat(count("SELECT COUNT(*) FROM \"order\" WHERE id = " + orderId + " AND status = 1"))
                .isEqualTo(1);
        assertThat(count("SELECT COUNT(*) FROM payment WHERE order_id = " + orderId + " AND status = 1"))
                .isEqualTo(1);
        assertThat(stock()).isEqualTo(99);

        // 部分退款成功后，订单操作不再被阻塞（管理员可发货）
        mockMvc.perform(put("/api/order/{id}/status", orderId).session(adminSession).param("action", "SHIP")
                        .param("shippingCompany", "顺丰速运").param("shippingNo", "SF9876543210"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value(2));

        String secondNo = applyRefund(buyerSession, orderId, "7899.00", "退剩余全部");
        mockMvc.perform(post("/api/refund/{refundNo}/approve", secondNo).session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value(2))
                .andExpect(jsonPath("$.data.remainingAmount").value(0.00));

        assertThat(count("SELECT COUNT(*) FROM \"order\" WHERE id = " + orderId + " AND status = 5"))
                .isEqualTo(1);
        assertThat(count("SELECT COUNT(*) FROM payment WHERE order_id = " + orderId + " AND status = 4"))
                .isEqualTo(1);
        assertThat(count("SELECT COUNT(*) FROM refund WHERE order_id = " + orderId + " AND status = 2"))
                .isEqualTo(2);
        assertThat(stock()).isEqualTo(100);

        mockMvc.perform(post("/api/refund/apply").session(buyerSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"orderId\":" + orderId + ",\"amount\":0.01,\"reason\":\"超额\"}"))
                .andExpect(status().isConflict());
    }

    @Test
    void invalidAndExcessiveAmountsAreRejected() throws Exception {
        User buyer = createUser("refund-amount");
        MockHttpSession session = sessionFor(buyer);
        Long orderId = createPaidOrder(session, buyer.getId(), "idem-refund-amount-0001",
                "MOCKTRADEREFA001");

        for (String amount : new String[]{"0", "-1", "1.001", "null", "\"abc\""}) {
            mockMvc.perform(post("/api/refund/apply").session(session)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"orderId\":" + orderId + ",\"amount\":" + amount + "}"))
                    .andExpect(status().isBadRequest());
        }

        applyRefund(session, orderId, "1000.00", "第一笔");
        User admin = createAdmin("refund-amount-admin");
        mockMvc.perform(post("/api/refund/{refundNo}/reject",
                        jdbcTemplate.queryForObject("SELECT refund_no FROM refund LIMIT 1", String.class))
                        .session(sessionFor(admin))
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isOk());

        // 拒绝后额度释放：7999 可重新申请，但 7999.01 不行
        mockMvc.perform(post("/api/refund/apply").session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"orderId\":" + orderId + ",\"amount\":7999.01}"))
                .andExpect(status().isConflict());
        applyRefund(session, orderId, "7999.00", "重新全额申请");
        assertThat(count("SELECT COUNT(*) FROM refund")).isEqualTo(2);
    }

    @Test
    void uncertainChannelFailureKeepsProcessingAndSyncCanComplete() throws Exception {
        User buyer = createUser("refund-timeout");
        User admin = createAdmin("refund-timeout-admin");
        MockHttpSession buyerSession = sessionFor(buyer);
        MockHttpSession adminSession = sessionFor(admin);
        Long orderId = createPaidOrder(buyerSession, buyer.getId(), "idem-refund-timeout-001",
                "MOCKTRADEREFT001");
        String refundNo = applyRefund(buyerSession, orderId, "100.00", "超时测试");

        PaymentGateway flaky = new MockPaymentGateway() {
            @Override
            public RefundResult refund(RefundCommand command) {
                throw new IllegalStateException("simulated network timeout");
            }
        };
        RefundServiceImplAccessor accessor = new RefundServiceImplAccessor(refundService, flaky);
        accessor.approve(refundNo);

        assertThat(count("SELECT COUNT(*) FROM refund WHERE refund_no = '" + refundNo
                + "' AND status = 1")).isEqualTo(1);
        mockMvc.perform(post("/api/refund/apply").session(buyerSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"orderId\":" + orderId + ",\"amount\":1.00}"))
                .andExpect(status().isConflict());

        // 使用正常网关同步：模拟网关没有该退款单时保持退款中
        mockMvc.perform(post("/api/refund/{refundNo}/sync", refundNo).session(adminSession))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value(1));

        // 渠道确认成功后落账（测试直接以成功结果驱动同一服务的审批恢复路径不可用，
        // 因此用带退款记录的网关验证 sync）。
        PaymentGateway recovered = new MockPaymentGateway() {
            @Override
            public RefundQueryResult queryRefund(String paymentNo, String refundNo) {
                return RefundQueryResult.queried("REFUND_SUCCESS", "100.00", "MOCKTRADEREFT001");
            }
        };
        RefundServiceImplAccessor recoveredAccessor = new RefundServiceImplAccessor(refundService, recovered);
        recoveredAccessor.sync(refundNo);

        assertThat(count("SELECT COUNT(*) FROM refund WHERE refund_no = '" + refundNo
                + "' AND status = 2")).isEqualTo(1);
        assertThat(count("SELECT COUNT(*) FROM \"order\" WHERE id = " + orderId + " AND status = 1"))
                .isEqualTo(1);
        assertThat(stock()).isEqualTo(99);
    }

    @Test
    void refundQueryWithMismatchedAmountDoesNotComplete() throws Exception {
        User buyer = createUser("refund-querybad");
        User admin = createAdmin("refund-querybad-admin");
        MockHttpSession buyerSession = sessionFor(buyer);
        Long orderId = createPaidOrder(buyerSession, buyer.getId(), "idem-refund-querybad-01",
                "MOCKTRADEREFQ001");
        String refundNo = applyRefund(buyerSession, orderId, "100.00", "金额不符");
        jdbcTemplate.update("UPDATE refund SET status = 1 WHERE refund_no = ?", refundNo);

        PaymentGateway badQuery = new MockPaymentGateway() {
            @Override
            public RefundQueryResult queryRefund(String paymentNo, String refundNo) {
                return RefundQueryResult.queried("REFUND_SUCCESS", "0.01", "MOCKTRADEREFQ001");
            }
        };
        RefundServiceImplAccessor accessor = new RefundServiceImplAccessor(refundService, badQuery);
        try {
            accessor.sync(refundNo);
        } catch (com.example.ecommerce.common.BusinessException ex) {
            assertThat(ex.getCode()).isEqualTo("REFUND_AMOUNT_MISMATCH");
        }
        assertThat(count("SELECT COUNT(*) FROM refund WHERE refund_no = '" + refundNo
                + "' AND status = 1")).isEqualTo(1);
        assertThat(stock()).isEqualTo(99);
    }

    /**
     * 退款服务按 provider 从注册表取网关。测试通过替换注册表中的 MOCK 实例模拟异常/恢复。
     */
    private static final class RefundServiceImplAccessor {
        private final RefundService service;
        private final PaymentGatewayRegistry registry;
        private final PaymentGateway replacement;

        RefundServiceImplAccessor(RefundService service, PaymentGateway gateway) {
            this.service = service;
            this.replacement = gateway;
            try {
                Object target = service;
                if (org.springframework.aop.support.AopUtils.isAopProxy(service)) {
                    target = ((org.springframework.aop.framework.Advised) service).getTargetSource().getTarget();
                }
                java.lang.reflect.Field field = findField(target.getClass(), "gatewayRegistry");
                field.setAccessible(true);
                registry = (PaymentGatewayRegistry) field.get(target);
            } catch (Exception ex) {
                throw new IllegalStateException(ex);
            }
            install();
        }

        void install() {
            try {
                Object target = service;
                if (org.springframework.aop.support.AopUtils.isAopProxy(service)) {
                    target = ((org.springframework.aop.framework.Advised) service).getTargetSource().getTarget();
                }
                java.util.Map<String, PaymentGateway> replacements = new java.util.LinkedHashMap<>();
                for (PaymentGateway candidate : allGateways(registry)) {
                    replacements.put(candidate.provider(),
                            candidate.provider().equals(replacement.provider()) ? replacement : candidate);
                }
                if (!replacements.containsKey(replacement.provider())) {
                    replacements.put(replacement.provider(), replacement);
                }
                String defaultProvider = registry.supports(replacement.provider())
                        ? registry.defaultProvider() : replacement.provider();
                java.lang.reflect.Field registryField = findField(target.getClass(), "gatewayRegistry");
                registryField.setAccessible(true);
                registryField.set(target, new PaymentGatewayRegistry(replacements, defaultProvider));
            } catch (Exception ex) {
                throw new IllegalStateException(ex);
            }
        }

        private static java.lang.reflect.Field findField(Class<?> type, String name) throws NoSuchFieldException {
            Class<?> current = type;
            while (current != null) {
                try {
                    return current.getDeclaredField(name);
                } catch (NoSuchFieldException ignored) {
                    current = current.getSuperclass();
                }
            }
            throw new NoSuchFieldException(name);
        }

        private java.util.List<PaymentGateway> allGateways(PaymentGatewayRegistry registry) {
            java.util.List<PaymentGateway> result = new java.util.ArrayList<>();
            for (PaymentGatewayRegistry.ChannelView channel : registry.channelViews()) {
                result.add(registry.get(channel.getProvider()));
            }
            return result;
        }

        void approve(String refundNo) {
            service.approve(refundNo, null, "异常测试");
        }

        void sync(String refundNo) {
            service.sync(refundNo);
        }
    }

    @Test
    void concurrentApprovalsCallChannelOnceAndRestoreStockOnce() throws Exception {
        User buyer = createUser("refund-approve-concurrent");
        User admin = createAdmin("refund-approve-concurrent-admin");
        MockHttpSession buyerSession = sessionFor(buyer);
        Long orderId = createPaidOrder(buyerSession, buyer.getId(), "idem-refund-appr-conc01",
                "MOCKTRADEREFAP01");
        String refundNo = applyRefund(buyerSession, orderId, "7999.00", "并发审批");

        java.util.concurrent.atomic.AtomicInteger channelCalls = new java.util.concurrent.atomic.AtomicInteger();
        PaymentGateway countingGateway = new MockPaymentGateway() {
            @Override
            public RefundResult refund(RefundCommand command) {
                channelCalls.incrementAndGet();
                try {
                    Thread.sleep(100);
                } catch (InterruptedException ex) {
                    Thread.currentThread().interrupt();
                }
                return super.refund(command);
            }
        };
        RefundServiceImplAccessor accessor = new RefundServiceImplAccessor(refundService, countingGateway);

        java.util.concurrent.ExecutorService executor = java.util.concurrent.Executors.newFixedThreadPool(2);
        java.util.concurrent.CountDownLatch start = new java.util.concurrent.CountDownLatch(1);
        java.util.concurrent.CountDownLatch done = new java.util.concurrent.CountDownLatch(2);
        java.util.List<String> outcomes = java.util.Collections.synchronizedList(new java.util.ArrayList<>());
        for (int i = 0; i < 2; i++) {
            executor.submit(() -> {
                try {
                    start.await();
                    refundService.approve(refundNo, null, "并发");
                    outcomes.add("OK");
                } catch (InterruptedException ex) {
                    Thread.currentThread().interrupt();
                    outcomes.add("Interrupted");
                } catch (RuntimeException ex) {
                    outcomes.add(ex.getClass().getSimpleName());
                } finally {
                    done.countDown();
                }
            });
        }
        start.countDown();
        assertThat(done.await(20, java.util.concurrent.TimeUnit.SECONDS)).isTrue();
        executor.shutdownNow();

        assertThat(outcomes).hasSize(2).contains("OK")
                .anyMatch(value -> value.contains("BusinessException"));
        assertThat(channelCalls.get()).isEqualTo(1);
        assertThat(count("SELECT COUNT(*) FROM refund WHERE refund_no = '" + refundNo + "' AND status = 2"))
                .isEqualTo(1);
        assertThat(count("SELECT COUNT(*) FROM \"order\" WHERE id = " + orderId + " AND status = 5"))
                .isEqualTo(1);
        assertThat(stock()).isEqualTo(100);

        // 成功后重复同步必须拒绝，不得再次回补库存
        mockMvc.perform(post("/api/refund/{refundNo}/sync", refundNo).session(sessionFor(admin)))
                .andExpect(status().isConflict());
        assertThat(stock()).isEqualTo(100);
    }

    @Test
    void concurrentSyncQueriesDoNotRestoreStockTwice() throws Exception {
        User buyer = createUser("refund-sync-concurrent");
        MockHttpSession buyerSession = sessionFor(buyer);
        Long orderId = createPaidOrder(buyerSession, buyer.getId(), "idem-refund-sync-conc01",
                "MOCKTRADEREFQS01");
        String refundNo = applyRefund(buyerSession, orderId, "7999.00", "并发查单");
        jdbcTemplate.update("UPDATE refund SET status = 1 WHERE refund_no = ?", refundNo);

        java.util.concurrent.atomic.AtomicInteger queries = new java.util.concurrent.atomic.AtomicInteger();
        PaymentGateway slowQuery = new MockPaymentGateway() {
            @Override
            public RefundQueryResult queryRefund(String paymentNo, String refundNo) {
                queries.incrementAndGet();
                try {
                    Thread.sleep(100);
                } catch (InterruptedException ex) {
                    Thread.currentThread().interrupt();
                }
                return RefundQueryResult.queried("REFUND_SUCCESS", "7999.00", "MOCKTRADEREFQS01");
            }
        };
        new RefundServiceImplAccessor(refundService, slowQuery);

        java.util.concurrent.ExecutorService executor = java.util.concurrent.Executors.newFixedThreadPool(2);
        java.util.concurrent.CountDownLatch start = new java.util.concurrent.CountDownLatch(1);
        java.util.concurrent.CountDownLatch done = new java.util.concurrent.CountDownLatch(2);
        java.util.List<String> outcomes = java.util.Collections.synchronizedList(new java.util.ArrayList<>());
        for (int i = 0; i < 2; i++) {
            executor.submit(() -> {
                try {
                    start.await();
                    refundService.sync(refundNo);
                    outcomes.add("OK");
                } catch (InterruptedException ex) {
                    Thread.currentThread().interrupt();
                    outcomes.add("Interrupted");
                } catch (RuntimeException ex) {
                    outcomes.add(ex.getClass().getSimpleName());
                } finally {
                    done.countDown();
                }
            });
        }
        start.countDown();
        assertThat(done.await(20, java.util.concurrent.TimeUnit.SECONDS)).isTrue();
        executor.shutdownNow();

        assertThat(queries.get()).isEqualTo(2);
        assertThat(outcomes).containsOnly("OK");
        assertThat(count("SELECT COUNT(*) FROM refund WHERE refund_no = '" + refundNo + "' AND status = 2"))
                .isEqualTo(1);
        assertThat(count("SELECT COUNT(*) FROM \"order\" WHERE id = " + orderId + " AND status = 5"))
                .isEqualTo(1);
        assertThat(stock()).isEqualTo(100);
    }

    @Test
    void concurrentApplicationsCannotOverReserveOrCreateTwoInflightRefunds() throws Exception {
        User buyer = createUser("refund-concurrent");
        MockHttpSession session = sessionFor(buyer);
        Long orderId = createPaidOrder(session, buyer.getId(), "idem-refund-concurrent-01",
                "MOCKTRADEREFC01");

        java.util.concurrent.ExecutorService executor = java.util.concurrent.Executors.newFixedThreadPool(2);
        java.util.concurrent.CountDownLatch ready = new java.util.concurrent.CountDownLatch(2);
        java.util.concurrent.CountDownLatch start = new java.util.concurrent.CountDownLatch(1);
        java.util.concurrent.CountDownLatch done = new java.util.concurrent.CountDownLatch(2);
        java.util.List<String> outcomes = java.util.Collections.synchronizedList(new java.util.ArrayList<>());
        for (int i = 0; i < 2; i++) {
            executor.submit(() -> {
                ready.countDown();
                try {
                    start.await();
                    com.example.ecommerce.dto.RefundApplyRequest request =
                            new com.example.ecommerce.dto.RefundApplyRequest();
                    request.setOrderId(orderId);
                    request.setAmount(new java.math.BigDecimal("5000.00"));
                    request.setReason("并发申请");
                    refundService.apply(buyer.getId(), request);
                    outcomes.add("OK");
                } catch (InterruptedException ex) {
                    Thread.currentThread().interrupt();
                    outcomes.add("Interrupted");
                } catch (RuntimeException ex) {
                    outcomes.add(ex.getClass().getSimpleName());
                } finally {
                    done.countDown();
                }
            });
        }
        ready.await(5, java.util.concurrent.TimeUnit.SECONDS);
        start.countDown();
        assertThat(done.await(20, java.util.concurrent.TimeUnit.SECONDS)).isTrue();
        executor.shutdownNow();

        assertThat(outcomes).containsExactlyInAnyOrder("OK", "BusinessException");
        assertThat(count("SELECT COUNT(*) FROM refund WHERE order_id = " + orderId)).isEqualTo(1);
        BigDecimal reserved = jdbcTemplate.queryForObject(
                "SELECT COALESCE(SUM(amount),0) FROM refund WHERE order_id = ? AND status IN (0,1,2)",
                BigDecimal.class, orderId);
        assertThat(reserved).isEqualByComparingTo("5000.00");
    }

    @Test
    void refundSuccessNotificationIsIdempotentAndProcessingNotificationDoesNotComplete() throws Exception {
        User buyer = createUser("refund-notify");
        MockHttpSession buyerSession = sessionFor(buyer);
        Long orderId = createPaidOrder(buyerSession, buyer.getId(), "idem-refund-notify-0001",
                "MOCKNOTIFY0001");
        String refundNo = applyRefund(buyerSession, orderId, "7999.00", "通知退款");
        jdbcTemplate.update("UPDATE refund SET status = 1 WHERE refund_no = ?", refundNo);
        String paymentNo = jdbcTemplate.queryForObject(
                "SELECT payment_no FROM refund WHERE refund_no = ?", String.class, refundNo);

        ChannelNotification processing = ChannelNotification.refund(paymentNo, refundNo,
                paymentGateway.appId(), null, "MOCKNOTIFY0001", "CHREF-N1", "PROCESSING",
                "7999.00", "EVT-REF-PROCESSING");
        refundService.handleRefundNotification(processing);
        assertThat(count("SELECT COUNT(*) FROM refund WHERE refund_no = '" + refundNo + "' AND status = 1"))
                .isEqualTo(1);

        ChannelNotification success = ChannelNotification.refund(paymentNo, refundNo,
                paymentGateway.appId(), null, "MOCKNOTIFY0001", "CHREF-N1", "SUCCESS",
                "7999.00", "EVT-REF-SUCCESS");
        refundService.handleRefundNotification(success);
        refundService.handleRefundNotification(success);
        assertThat(count("SELECT COUNT(*) FROM refund WHERE refund_no = '" + refundNo + "' AND status = 2"))
                .isEqualTo(1);
        assertThat(stock()).isEqualTo(100);
    }

    @Test
    void wechatPartialAndFinalRefundUseOriginalChannelAndRestoreStockOnce() throws Exception {
        verifyChannelRefundLifecycle("WECHAT", "wx_app", "wx_mch");
    }

    @Test
    void douyinPartialAndFinalRefundUseOriginalChannelAndRestoreStockOnce() throws Exception {
        verifyChannelRefundLifecycle("DOUYIN", "dy_app", "dy_mch");
    }

    private void verifyChannelRefundLifecycle(String provider, String appId, String mchId) throws Exception {
        RecordingChannelGateway gateway = new RecordingChannelGateway(provider, appId, mchId);
        installGateway(gateway);
        User buyer = createUser("refund-" + provider.toLowerCase());
        User admin = createAdmin("refund-" + provider.toLowerCase() + "-admin");
        MockHttpSession buyerSession = sessionFor(buyer);
        MockHttpSession adminSession = sessionFor(admin);
        Long orderId = createOrder(buyerSession, buyer.getId(), "idem-refund-" + provider + "-001");
        String paymentNo = "PAY" + provider + System.currentTimeMillis();
        jdbcTemplate.update("INSERT INTO payment (payment_no, order_id, user_id, provider, amount, status,"
                        + " channel_trade_no, idempotency_key, paid_time, expire_time, create_time, update_time)"
                        + " VALUES (?, ?, ?, ?, 7999.00, 1, ?, ?, CURRENT_TIMESTAMP,"
                        + " CURRENT_TIMESTAMP + INTERVAL '30 minutes', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)",
                paymentNo, orderId, buyer.getId(), provider, provider + "TRADE0001",
                "idem-refund-" + provider + "-002");
        jdbcTemplate.update("UPDATE \"order\" SET status = 1 WHERE id = ?", orderId);

        String firstRefundNo = applyRefund(buyerSession, orderId, "100.00", "部分退款");
        mockMvc.perform(post("/api/refund/{refundNo}/approve", firstRefundNo).session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"remark\":\"同意\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value(2));
        assertThat(gateway.refundCommands).isEqualTo(1);
        assertThat(gateway.lastTotalAmount).isEqualByComparingTo("7999.00");
        assertThat(gateway.lastAmount).isEqualByComparingTo("100.00");
        assertThat(stock()).isEqualTo(99);

        String finalRefundNo = applyRefund(buyerSession, orderId, "7899.00", "剩余退款");
        mockMvc.perform(post("/api/refund/{refundNo}/approve", finalRefundNo).session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"remark\":\"同意\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value(2));
        assertThat(gateway.refundCommands).isEqualTo(2);
        assertThat(count("SELECT COUNT(*) FROM payment WHERE payment_no = '" + paymentNo + "' AND status = 4"))
                .isEqualTo(1);
        assertThat(count("SELECT COUNT(*) FROM \"order\" WHERE id = " + orderId + " AND status = 5"))
                .isEqualTo(1);
        assertThat(stock()).isEqualTo(100);
    }

    private void installGateway(PaymentGateway replacement) {
        RefundServiceImplAccessor accessor = new RefundServiceImplAccessor(refundService, replacement);
        accessor.install();
    }

    private void pay(String paymentNo, String tradeNo) throws Exception {
        Map<String, String> notify = ((MockPaymentGateway) paymentGateway)
                .buildSuccessNotify(paymentNo, tradeNo, "7999.00");
        MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
        notify.forEach(form::add);
        mockMvc.perform(post("/api/payment/notify/mock")
                        .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                        .params(form))
                .andExpect(status().isOk());
    }

    private String applyRefund(MockHttpSession session, Long orderId, String reason) throws Exception {
        return applyRefund(session, orderId, "7999.00", reason);
    }

    private String applyRefund(MockHttpSession session, Long orderId, String amount, String reason)
            throws Exception {
        String response = mockMvc.perform(post("/api/refund/apply").session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"orderId\":" + orderId + ",\"amount\":" + amount
                                + ",\"reason\":\"" + reason + "\"}"))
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
        return createPayment(session, orderId, key, null);
    }

    private String createPayment(MockHttpSession session, Long orderId, String key, String provider)
            throws Exception {
        String providerField = provider == null ? "" : ",\"provider\":\"" + provider + "\"";
        String response = mockMvc.perform(post("/api/payment/create").session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"orderId\":" + orderId + ",\"idempotencyKey\":\"" + key + "\""
                                + providerField + "}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.paymentNo").isString())
                .andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(response).path("data").path("paymentNo").asText();
    }

    private static final class RecordingChannelGateway implements PaymentGateway {
        private final String provider;
        private final String appId;
        private final String mchId;
        int refundCommands;
        BigDecimal lastAmount;
        BigDecimal lastTotalAmount;

        RecordingChannelGateway(String provider, String appId, String mchId) {
            this.provider = provider;
            this.appId = appId;
            this.mchId = mchId;
        }

        @Override public String provider() { return provider; }
        @Override public String appId() { return appId; }
        @Override public String mchId() { return mchId; }
        @Override public PaymentLaunchResult launch(PaymentLaunchCommand command) {
            throw new UnsupportedOperationException();
        }
        @Override public PaymentQueryResult query(String paymentNo) {
            throw new UnsupportedOperationException();
        }
        @Override public RefundResult refund(RefundCommand command) {
            refundCommands++;
            lastAmount = command.getAmount();
            lastTotalAmount = command.getTotalAmount();
            return RefundResult.success(provider + "REFUND" + refundCommands);
        }
        @Override public RefundQueryResult queryRefund(String paymentNo, String refundNo) {
            return RefundQueryResult.queried("REFUND_SUCCESS", lastAmount.toPlainString(), "CHREF1");
        }
        @Override public ChannelNotification parseNotification(PaymentNotification notification) {
            throw new UnsupportedOperationException();
        }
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
