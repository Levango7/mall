package com.example.ecommerce;

import com.example.ecommerce.common.BusinessException;
import com.example.ecommerce.common.CurrentUser;
import com.example.ecommerce.dto.RefundAttachmentView;
import com.example.ecommerce.dto.RefundAuditAction;
import com.example.ecommerce.dto.RefundAuditLogView;
import com.example.ecommerce.dto.RefundStatus;
import com.example.ecommerce.entity.User;
import com.example.ecommerce.mapper.UserMapper;
import com.example.ecommerce.payment.ChannelNotification;
import com.example.ecommerce.payment.PaymentGateway;
import com.example.ecommerce.service.RefundAttachmentService;
import com.example.ecommerce.service.RefundService;
import com.example.ecommerce.service.UserService;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** P2-A：明细退款、退货流程、数量/金额与库存规则 */
@SpringBootTest
@AutoConfigureMockMvc
class AfterSaleRefundIntegrationTest {
    private static final long PRODUCT_ID = 3001L;
    private static final BigDecimal PRICE = new BigDecimal("100.00");

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private JdbcTemplate jdbcTemplate;
    @Autowired private UserService userService;
    @Autowired private UserMapper userMapper;
    @Autowired private RefundService refundService;
    @Autowired private RefundAttachmentService refundAttachmentService;
    @Autowired private PaymentGateway paymentGateway;
    @org.springframework.beans.factory.annotation.Value("${app.after-sale.return-recipient}")
    private String returnRecipient;
    @org.springframework.beans.factory.annotation.Value("${app.after-sale.return-address}")
    private String returnAddress;
    @org.springframework.beans.factory.annotation.Value("${app.after-sale.attachment-dir}")
    private String attachmentDir;

    @BeforeEach
    void cleanUp() {
        jdbcTemplate.execute("TRUNCATE TABLE refund_item, refund, payment_notify_log, payment,"
                + " order_item, \"order\", cart, coupon_event_log, user_coupon, coupon_scope,"
                + " coupon_template, user_address, \"user\" RESTART IDENTITY CASCADE");
        jdbcTemplate.update("DELETE FROM product_sku WHERE product_id = ?", PRODUCT_ID);
        jdbcTemplate.update("DELETE FROM product_spec WHERE product_id = ?", PRODUCT_ID);
        jdbcTemplate.update("DELETE FROM product WHERE id = ?", PRODUCT_ID);
        jdbcTemplate.update("INSERT INTO product (id, name, description, price, stock, image,"
                        + " category_id, status, has_sku, create_time, update_time)"
                        + " VALUES (?, '售后测试商品', 'after-sale', 100.00, 100, NULL, 1, 1, FALSE,"
                        + " CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)", PRODUCT_ID);
    }

    @Test
    void itemizedQuoteAndApplyCalculateServerSideAmountAndReserveQuantity() throws Exception {
        User buyer = createUser("aftersale-buyer-quote");
        MockHttpSession session = sessionFor(buyer);
        long orderId = createPaidOrder(buyer.getId(), 3, null);
        long itemId = orderItemId(orderId);

        Map<String, Object> request = applyPayload(orderId, 1,
                Collections.singletonList(item(itemId, 2)), "明细退款");
        mockMvc.perform(post("/api/refund/quote").session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalAmount").value(200.00))
                .andExpect(jsonPath("$.data.items[0].grossAmount").value(200.00))
                .andExpect(jsonPath("$.data.items[0].refundAmount").value(200.00));

        String refundNo = apply(session, request);
        assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM refund_item WHERE refund_id ="
                + " (SELECT id FROM refund WHERE refund_no = ?)", Integer.class, refundNo)).isEqualTo(1);
        assertThat(jdbcTemplate.queryForObject("SELECT refund_mode FROM \"order\" WHERE id = ?",
                Integer.class, orderId)).isEqualTo(2);

        mockMvc.perform(get("/api/refund/order/{orderId}/refundable", orderId).session(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.hasInflight").value(true))
                .andExpect(jsonPath("$.data.items[0].inflightQuantity").value(2))
                .andExpect(jsonPath("$.data.items[0].refundableQuantity").value(1))
                .andExpect(jsonPath("$.data.items[0].refundableAmount").value(100.00));

        // 订单详情使用同一口径：在途金额也必须从剩余可退金额中扣除
        mockMvc.perform(get("/api/order/detail/{orderId}", orderId).session(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items[0].inflightQuantity").value(2))
                .andExpect(jsonPath("$.data.items[0].refundableQuantity").value(1))
                .andExpect(jsonPath("$.data.items[0].refundableAmount").value(100.00));

        // 在途数量已预留，不能重复申请
        mockMvc.perform(post("/api/refund/apply").session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("REFUND_IN_PROGRESS"));
    }

    @Test
    void rejectedOrCancelledApplicationReleasesQuantityForRetry() throws Exception {
        User buyer = createUser("aftersale-buyer-release");
        User admin = createAdmin("aftersale-admin-release");
        MockHttpSession buyerSession = sessionFor(buyer);
        MockHttpSession adminSession = sessionFor(admin);
        long orderId = createPaidOrder(buyer.getId(), 2, null);
        long itemId = orderItemId(orderId);
        Map<String, Object> payload = applyPayload(orderId, 1,
                Collections.singletonList(item(itemId, 1)), "撤回后重提");
        String first = apply(buyerSession, payload);

        mockMvc.perform(post("/api/refund/{refundNo}/cancel", first).session(buyerSession))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value(5));

        mockMvc.perform(get("/api/refund/order/{orderId}/refundable", orderId).session(buyerSession))
                .andExpect(jsonPath("$.data.hasInflight").value(false))
                .andExpect(jsonPath("$.data.items[0].refundableQuantity").value(2));

        String second = apply(buyerSession, payload);
        mockMvc.perform(post("/api/refund/{refundNo}/reject", second).session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"remark\":\"测试拒绝\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value(4));

        mockMvc.perform(post("/api/refund/apply").session(buyerSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(payload)))
                .andExpect(status().isOk());
    }

    @Test
    void quantityModeAndCrossOrderValidationPreventOverRefund() throws Exception {
        User buyer = createUser("aftersale-buyer-validation");
        MockHttpSession session = sessionFor(buyer);
        long orderId = createPaidOrder(buyer.getId(), 1, null);
        long itemId = orderItemId(orderId);

        mockMvc.perform(post("/api/refund/apply").session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(applyPayload(orderId, 1,
                                Collections.singletonList(item(itemId, 2)), "超数量"))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("REFUND_QUANTITY_EXCEEDED"));

        mockMvc.perform(post("/api/refund/apply").session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(applyPayload(orderId, 1,
                                Arrays.asList(item(itemId, 1), item(itemId, 1)), "重复明细"))))
                .andExpect(status().isBadRequest());

        long otherOrder = createPaidOrder(buyer.getId(), 1, "OTHER");
        long otherItem = orderItemId(otherOrder);
        mockMvc.perform(post("/api/refund/apply").session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(applyPayload(orderId, 1,
                                Collections.singletonList(item(otherItem, 1)), "跨订单"))))
                .andExpect(status().isBadRequest());

        assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM refund WHERE order_id = ?",
                Integer.class, orderId)).isZero();
    }

    @Test
    void amountAndItemizedModesCannotBeMixed() throws Exception {
        User buyer = createUser("aftersale-buyer-mode");
        User admin = createAdmin("aftersale-admin-mode");
        MockHttpSession buyerSession = sessionFor(buyer);
        MockHttpSession adminSession = sessionFor(admin);
        long orderId = createPaidOrder(buyer.getId(), 2, null);
        long itemId = orderItemId(orderId);

        Map<String, Object> amountRequest = new HashMap<>();
        amountRequest.put("orderId", orderId);
        amountRequest.put("amount", 10.00);
        amountRequest.put("reason", "金额模式");
        String refundNo = apply(buyerSession, amountRequest);
        // 拒绝后可再次申请，但模式仍固定为金额模式
        mockMvc.perform(post("/api/refund/{refundNo}/reject", refundNo).session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isOk());

        mockMvc.perform(post("/api/refund/apply").session(buyerSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(applyPayload(orderId, 1,
                                Collections.singletonList(item(itemId, 1)), "切换模式"))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("REFUND_MODE_CONFLICT"));
    }

    @Test
    void returnRefundWaitsForShipmentAndReceiptBeforeChannelRefund() throws Exception {
        User buyer = createUser("aftersale-buyer-return");
        User admin = createAdmin("aftersale-admin-return");
        User other = createUser("aftersale-other-return");
        MockHttpSession buyerSession = sessionFor(buyer);
        MockHttpSession adminSession = sessionFor(admin);
        MockHttpSession otherSession = sessionFor(other);
        long orderId = createPaidOrder(buyer.getId(), 1, null);
        jdbcTemplate.update("UPDATE \"order\" SET status = 2, ship_time = CURRENT_TIMESTAMP WHERE id = ?", orderId);
        long itemId = orderItemId(orderId);

        String refundNo = apply(buyerSession, applyPayload(orderId, 2,
                Collections.singletonList(item(itemId, 1)), "退货退款"));

        mockMvc.perform(post("/api/refund/{refundNo}/return-ship", refundNo).session(buyerSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"shippingCompany\":\"顺丰\",\"shippingNo\":\"SF123\"}"))
                .andExpect(status().isConflict());

        mockMvc.perform(post("/api/refund/{refundNo}/approve", refundNo).session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"remark\":\"同意退货\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value(6))
                .andExpect(jsonPath("$.data.returnRecipientName").value(returnRecipient))
                .andExpect(jsonPath("$.data.returnAddress").value(returnAddress))
                .andExpect(jsonPath("$.data.returnAddress").value(
                        org.hamcrest.Matchers.containsString("仅本地演示")));
        assertReturnInflightBlocksNewApplication(buyerSession, orderId, itemId);

        mockMvc.perform(post("/api/refund/{refundNo}/return-ship", refundNo).session(otherSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"shippingCompany\":\"顺丰\",\"shippingNo\":\"SF123\"}"))
                .andExpect(status().isNotFound());

        mockMvc.perform(post("/api/refund/{refundNo}/return-ship", refundNo).session(buyerSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"shippingCompany\":\"顺丰\",\"shippingNo\":\"SF123\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value(7))
                .andExpect(jsonPath("$.data.returnShippingNo").value("SF123"));
        assertReturnInflightBlocksNewApplication(buyerSession, orderId, itemId);

        mockMvc.perform(post("/api/refund/{refundNo}/confirm-receipt", refundNo).session(buyerSession)
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isForbidden());

        mockMvc.perform(post("/api/refund/{refundNo}/confirm-receipt", refundNo).session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"remark\":\"收到退货\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value(2));

        assertThat(jdbcTemplate.queryForObject("SELECT stock FROM product WHERE id = ?",
                Integer.class, PRODUCT_ID)).isEqualTo(100);
        assertThat(jdbcTemplate.queryForObject("SELECT refunded_quantity FROM order_item WHERE id = ?",
                Integer.class, itemId)).isEqualTo(1);

        List<RefundAuditLogView> logs = refundService.auditLogs(buyer.getId(), false, refundNo);
        assertThat(logs).extracting(RefundAuditLogView::getAction).containsExactly(
                RefundAuditAction.APPLY, RefundAuditAction.APPROVE, RefundAuditAction.RETURN_SHIP,
                RefundAuditAction.CONFIRM_RECEIPT, RefundAuditAction.CHANNEL_SUCCESS);
        assertThat(logs).extracting(RefundAuditLogView::getOperatorRole)
                .containsExactly(0, 1, 0, 1, 2);
        assertThat(logs.get(2).getRemark()).isEqualTo("顺丰 SF123");
    }

    @Test
    void shippedOnlyRefundDoesNotRestoreStockAndDuplicateSuccessIsIdempotent() throws Exception {
        User buyer = createUser("aftersale-buyer-shipped");
        User admin = createAdmin("aftersale-admin-shipped");
        MockHttpSession buyerSession = sessionFor(buyer);
        MockHttpSession adminSession = sessionFor(admin);
        long orderId = createPaidOrder(buyer.getId(), 1, null);
        jdbcTemplate.update("UPDATE \"order\" SET status = 2, ship_time = CURRENT_TIMESTAMP WHERE id = ?", orderId);
        long itemId = orderItemId(orderId);

        String refundNo = apply(buyerSession, applyPayload(orderId, 1,
                Collections.singletonList(item(itemId, 1)), "已发货仅退款"));
        mockMvc.perform(post("/api/refund/{refundNo}/approve", refundNo).session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value(2));

        assertThat(jdbcTemplate.queryForObject("SELECT stock FROM product WHERE id = ?",
                Integer.class, PRODUCT_ID)).isEqualTo(99);
        assertThat(jdbcTemplate.queryForObject("SELECT stock_restored FROM refund WHERE refund_no = ?",
                Boolean.class, refundNo)).isFalse();
        assertThat(jdbcTemplate.queryForObject("SELECT status FROM \"order\" WHERE id = ?",
                Integer.class, orderId)).isEqualTo(5);
    }

    @Test
    void duplicateSuccessNotificationDoesNotRestoreStockOrAccumulateRefundedQuantityTwice() throws Exception {
        User buyer = createUser("aftersale-buyer-duplicate");
        User admin = createAdmin("aftersale-admin-duplicate");
        MockHttpSession buyerSession = sessionFor(buyer);
        MockHttpSession adminSession = sessionFor(admin);
        long orderId = createPaidOrder(buyer.getId(), 1, null);
        long itemId = orderItemId(orderId);
        String refundNo = apply(buyerSession, applyPayload(orderId, 1,
                Collections.singletonList(item(itemId, 1)), "重复通知"));
        mockMvc.perform(post("/api/refund/{refundNo}/approve", refundNo).session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value(2));
        assertThat(jdbcTemplate.queryForObject("SELECT stock FROM product WHERE id = ?",
                Integer.class, PRODUCT_ID)).isEqualTo(100);

        String paymentNo = jdbcTemplate.queryForObject("SELECT payment_no FROM refund WHERE refund_no = ?",
                String.class, refundNo);
        ChannelNotification notification = ChannelNotification.refund(paymentNo, refundNo,
                paymentGateway.appId(), null, "TRADE-DUP", "CHREF-DUP", "SUCCESS",
                "100.00", "EVT-DUP-1");
        refundService.handleRefundNotification(notification);
        refundService.handleRefundNotification(notification);

        assertThat(jdbcTemplate.queryForObject("SELECT stock FROM product WHERE id = ?",
                Integer.class, PRODUCT_ID)).isEqualTo(100);
        assertThat(jdbcTemplate.queryForObject("SELECT refunded_quantity FROM order_item WHERE id = ?",
                Integer.class, itemId)).isEqualTo(1);
        assertThat(jdbcTemplate.queryForObject("SELECT stock_restored FROM refund WHERE refund_no = ?",
                Boolean.class, refundNo)).isTrue();
        assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM refund_audit_log"
                        + " WHERE action = 'CHANNEL_SUCCESS' AND refund_id ="
                        + " (SELECT id FROM refund WHERE refund_no = ?)",
                Integer.class, refundNo)).isEqualTo(1);
    }

    @Test
    void completedOrderAfterSevenDayWindowIsRejectedButHistoricalNullTimeIsAllowed() throws Exception {
        User buyer = createUser("aftersale-buyer-window");
        MockHttpSession session = sessionFor(buyer);
        long orderId = createPaidOrder(buyer.getId(), 1, null);
        jdbcTemplate.update("UPDATE \"order\" SET status = 3, complete_time = ? WHERE id = ?",
                new Date(System.currentTimeMillis() - 8L * 24 * 60 * 60 * 1000), orderId);
        long itemId = orderItemId(orderId);

        mockMvc.perform(post("/api/refund/apply").session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(applyPayload(orderId, 1,
                                Collections.singletonList(item(itemId, 1)), "超期"))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("REFUND_WINDOW_CLOSED"));

        jdbcTemplate.update("UPDATE \"order\" SET complete_time = NULL WHERE id = ?", orderId);
        mockMvc.perform(post("/api/refund/apply").session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(applyPayload(orderId, 1,
                                Collections.singletonList(item(itemId, 1)), "历史完成单"))))
                .andExpect(status().isOk());
    }

    @Test
    void orderDetailExposesRefundedAmountsAndDiscountAllocation() throws Exception {
        User buyer = createUser("aftersale-buyer-detail");
        MockHttpSession session = sessionFor(buyer);
        long orderId = createPaidOrder(buyer.getId(), 2, null);
        jdbcTemplate.update("UPDATE order_item SET discount_amount = 20.00 WHERE order_id = ?", orderId);

        mockMvc.perform(get("/api/order/detail/{id}", orderId).session(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items[0].discountAmount").value(20.00))
                .andExpect(jsonPath("$.data.items[0].netAmount").value(180.00))
                .andExpect(jsonPath("$.data.items[0].refundableQuantity").value(2))
                .andExpect(jsonPath("$.data.items[0].refundableAmount").value(180.00));

        jdbcTemplate.update("UPDATE \"order\" SET status = 3, complete_time = ? WHERE id = ?",
                new Date(System.currentTimeMillis() - 24L * 60 * 60 * 1000), orderId);
        mockMvc.perform(get("/api/order/detail/{id}", orderId).session(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.refundDeadline").isNotEmpty());
    }

    @Test
    void auditLogRecordsApplyRejectApproveAndChannelResultWithOperators() throws Exception {
        User buyer = createUser("aftersale-audit-buyer");
        User admin = createAdmin("aftersale-audit-admin");
        User other = createUser("aftersale-audit-other");
        MockHttpSession buyerSession = sessionFor(buyer);
        MockHttpSession adminSession = sessionFor(admin);
        long orderId = createPaidOrder(buyer.getId(), 1, null);
        long itemId = orderItemId(orderId);

        String rejectedNo = apply(buyerSession, applyPayload(orderId, 1,
                Collections.singletonList(item(itemId, 1)), "凭证不清晰"));
        mockMvc.perform(post("/api/refund/{refundNo}/reject", rejectedNo).session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"remark\":\"请补充凭证\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value(4));

        List<RefundAuditLogView> rejected = refundService.auditLogs(buyer.getId(), false, rejectedNo);
        assertThat(rejected).extracting(RefundAuditLogView::getAction)
                .containsExactly(RefundAuditAction.APPLY, RefundAuditAction.REJECT);
        assertThat(rejected.get(0).getFromStatus()).isNull();
        assertThat(rejected.get(0).getToStatus()).isEqualTo(RefundStatus.PENDING_AUDIT);
        assertThat(rejected.get(0).getOperatorId()).isEqualTo(buyer.getId());
        assertThat(rejected.get(1).getFromStatus()).isEqualTo(RefundStatus.PENDING_AUDIT);
        assertThat(rejected.get(1).getToStatus()).isEqualTo(RefundStatus.REJECTED);
        assertThat(rejected.get(1).getOperatorId()).isEqualTo(admin.getId());
        assertThat(rejected.get(1).getRemark()).isEqualTo("请补充凭证");
        assertThat(rejected.get(1).getActionText()).isEqualTo("拒绝售后");

        BusinessException denied = catchThrowableOfType(
                () -> refundService.auditLogs(other.getId(), false, rejectedNo), BusinessException.class);
        assertThat(denied.getCode()).isEqualTo("NOT_FOUND");

        String approvedNo = apply(buyerSession, applyPayload(orderId, 1,
                Collections.singletonList(item(itemId, 1)), "再次申请"));
        mockMvc.perform(post("/api/refund/{refundNo}/approve", approvedNo).session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"remark\":\"同意退款\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value(2));

        List<RefundAuditLogView> approved = refundService.auditLogs(buyer.getId(), false, approvedNo);
        assertThat(approved).extracting(RefundAuditLogView::getAction).containsExactly(
                RefundAuditAction.APPLY, RefundAuditAction.APPROVE, RefundAuditAction.CHANNEL_SUCCESS);
        assertThat(approved).extracting(RefundAuditLogView::getOperatorRole)
                .containsExactly(0, 1, 2);
    }

    @Test
    void attachmentUploadListAndDeleteEnforceOwnershipStatusAndCleanup() throws Exception {
        User buyer = createUser("aftersale-file-buyer");
        User other = createUser("aftersale-file-other");
        MockHttpSession buyerSession = sessionFor(buyer);
        long orderId = createPaidOrder(buyer.getId(), 1, null);
        long itemId = orderItemId(orderId);
        String refundNo = apply(buyerSession, applyPayload(orderId, 1,
                Collections.singletonList(item(itemId, 1)), "上传凭证"));

        MockMultipartFile image = new MockMultipartFile("file", "proof.png",
                "image/png", new byte[]{1, 2, 3});
        RefundAttachmentView uploaded = refundAttachmentService.upload(
                buyer.getId(), false, refundNo, image);
        String expectedUrl = "api/refund/" + refundNo + "/attachments/" + uploaded.getId() + "/file";
        assertThat(uploaded.getFileUrl()).isEqualTo(expectedUrl);
        String storedUrl = jdbcTemplate.queryForObject(
                "SELECT file_url FROM refund_attachment WHERE id = ?", String.class, uploaded.getId());
        Path stored = Paths.get(attachmentDir).toAbsolutePath().normalize()
                .resolve(storedUrl.substring("/uploads/refund/".length()));
        assertThat(Files.exists(stored)).isTrue();
        assertThat(refundAttachmentService.list(buyer.getId(), false, refundNo))
                .singleElement()
                .extracting(RefundAttachmentView::getFileUrl).isEqualTo(expectedUrl);
        RefundAttachmentService.AttachmentContent content = refundAttachmentService.download(
                buyer.getId(), false, refundNo, uploaded.getId());
        assertThat(content.contentType()).isEqualTo("image/png");
        assertThat(content.fileName()).isEqualTo("proof.png");
        assertThat(content.contentLength()).isEqualTo(3L);

        BusinessException notOwner = catchThrowableOfType(
                () -> refundAttachmentService.list(other.getId(), false, refundNo),
                BusinessException.class);
        assertThat(notOwner.getCode()).isEqualTo("NOT_FOUND");
        BusinessException notOwnerDownload = catchThrowableOfType(
                () -> refundAttachmentService.download(other.getId(), false, refundNo, uploaded.getId()),
                BusinessException.class);
        assertThat(notOwnerDownload.getCode()).isEqualTo("NOT_FOUND");
        BusinessException notOwnerUpload = catchThrowableOfType(
                () -> refundAttachmentService.upload(other.getId(), false, refundNo, image),
                BusinessException.class);
        assertThat(notOwnerUpload.getCode()).isEqualTo("NOT_FOUND");

        MockMultipartFile exe = new MockMultipartFile("file", "hack.exe",
                "application/octet-stream", new byte[]{1});
        BusinessException badType = catchThrowableOfType(
                () -> refundAttachmentService.upload(buyer.getId(), false, refundNo, exe),
                BusinessException.class);
        assertThat(badType.getCode()).isEqualTo("INVALID_ARGUMENT");

        refundAttachmentService.delete(buyer.getId(), false, refundNo, uploaded.getId());
        assertThat(refundAttachmentService.list(buyer.getId(), false, refundNo)).isEmpty();
        assertThat(Files.exists(stored)).isFalse();

        refundAttachmentService.upload(buyer.getId(), false, refundNo, image);
        mockMvc.perform(post("/api/refund/{refundNo}/cancel", refundNo).session(buyerSession))
                .andExpect(status().isOk());
        BusinessException closed = catchThrowableOfType(
                () -> refundAttachmentService.upload(buyer.getId(), false, refundNo, image),
                BusinessException.class);
        assertThat(closed.getCode()).isEqualTo("REFUND_NOT_PENDING");
    }

    @Test
    void attachmentAndAuditEndpointsExposeDataAndRejectOutsiders() throws Exception {
        User buyer = createUser("aftersale-api-buyer");
        User other = createUser("aftersale-api-other");
        MockHttpSession buyerSession = sessionFor(buyer);
        MockHttpSession otherSession = sessionFor(other);
        long orderId = createPaidOrder(buyer.getId(), 1, null);
        long itemId = orderItemId(orderId);
        String refundNo = apply(buyerSession, applyPayload(orderId, 1,
                Collections.singletonList(item(itemId, 1)), "接口验收"));

        MockMultipartFile file = new MockMultipartFile("file", "api-proof.pdf",
                "application/pdf", new byte[]{1, 2, 3});
        String uploadBody = mockMvc.perform(multipart("/api/refund/{refundNo}/attachments", refundNo)
                        .file(file).session(buyerSession))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.fileName").value("api-proof.pdf"))
                .andExpect(jsonPath("$.data.fileUrl").value(
                        org.hamcrest.Matchers.startsWith("api/refund/" + refundNo + "/attachments/")))
                .andReturn().getResponse().getContentAsString();
        long attachmentId = objectMapper.readTree(uploadBody).path("data").path("id").asLong();

        mockMvc.perform(get("/api/refund/{refundNo}/attachments", refundNo).session(buyerSession))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(1))
                .andExpect(jsonPath("$.data[0].fileUrl").value(
                        "api/refund/" + refundNo + "/attachments/" + attachmentId + "/file"));

        mockMvc.perform(get("/api/refund/{refundNo}/attachments/{attachmentId}/file",
                        refundNo, attachmentId).session(buyerSession))
                .andExpect(status().isOk())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers
                        .header().string("Content-Type", "application/pdf"))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers
                        .header().string("Cache-Control", org.hamcrest.Matchers.containsString("no-store")))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers
                        .content().bytes(new byte[]{1, 2, 3}));
        mockMvc.perform(get("/api/refund/{refundNo}/attachments/{attachmentId}/file",
                        refundNo, attachmentId).session(otherSession))
                .andExpect(status().isNotFound());
        mockMvc.perform(get("/api/refund/{refundNo}/attachments/{attachmentId}/file",
                        refundNo, attachmentId))
                .andExpect(status().isUnauthorized());
        // 旧公开静态路径不再暴露售后凭证
        mockMvc.perform(get("/uploads/refund/{refundId}/any.png", 1))
                .andExpect(status().isNotFound());

        mockMvc.perform(get("/api/refund/{refundNo}/audit-logs", refundNo).session(buyerSession))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].action").value(RefundAuditAction.APPLY))
                .andExpect(jsonPath("$.data[0].actionText").value("提交申请"))
                .andExpect(jsonPath("$.data[0].toStatus").value(0));

        mockMvc.perform(get("/api/refund/{refundNo}/attachments", refundNo).session(otherSession))
                .andExpect(status().isNotFound());
        mockMvc.perform(get("/api/refund/{refundNo}/audit-logs", refundNo).session(otherSession))
                .andExpect(status().isNotFound());

        mockMvc.perform(delete("/api/refund/{refundNo}/attachments/{attachmentId}",
                        refundNo, attachmentId).session(buyerSession))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/refund/{refundNo}/attachments", refundNo).session(buyerSession))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(0));
    }

    private void assertReturnInflightBlocksNewApplication(MockHttpSession session, long orderId,
                                                            long itemId) throws Exception {
        mockMvc.perform(get("/api/refund/order/{orderId}/refundable", orderId).session(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.hasInflight").value(true))
                .andExpect(jsonPath("$.data.refundable").value(false))
                .andExpect(jsonPath("$.data.items[0].refundableQuantity").value(0))
                .andExpect(jsonPath("$.data.items[0].refundableAmount").value(0.00));
        mockMvc.perform(post("/api/refund/apply").session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(applyPayload(orderId, 1,
                                Collections.singletonList(item(itemId, 1)), "退货中重复申请"))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("REFUND_IN_PROGRESS"));
    }

    @Test
    void adminListAndDetailExposeBuyerUsernameOnlyToAdmin() throws Exception {
        User buyer = createUser("aftersale-buyer-info");
        User other = createUser("aftersale-other-buyer");
        User admin = createAdmin("aftersale-admin-info");
        MockHttpSession buyerSession = sessionFor(buyer);
        long orderId = createPaidOrder(buyer.getId(), 1, null);
        String refundNo = apply(buyerSession, applyPayload(orderId, 1,
                Collections.singletonList(item(orderItemId(orderId), 1)), "买家信息断言"));

        // 管理员列表与详情返回退款所属买家用户名
        mockMvc.perform(get("/api/refund/list").session(sessionFor(admin)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].refundNo").value(refundNo))
                .andExpect(jsonPath("$.data[0].buyerUsername").value(buyer.getUsername()));
        mockMvc.perform(get("/api/refund/detail").param("refundNo", refundNo).session(sessionFor(admin)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.buyerUsername").value(buyer.getUsername()));

        // 买家调用不下发买家用户名，且只能看到自己的售后单
        mockMvc.perform(get("/api/refund/list").session(buyerSession))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(1))
                .andExpect(jsonPath("$.data[0].buyerUsername").value(org.hamcrest.Matchers.nullValue()));
        mockMvc.perform(get("/api/refund/detail").param("refundNo", refundNo).session(buyerSession))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.buyerUsername").value(org.hamcrest.Matchers.nullValue()));
        mockMvc.perform(get("/api/refund/list").session(sessionFor(other)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(0));
        mockMvc.perform(get("/api/refund/detail").param("refundNo", refundNo).session(sessionFor(other)))
                .andExpect(status().isNotFound());
    }

    private long createPaidOrder(long userId, int quantity, String idempotencySuffix) throws Exception {
        String suffix = idempotencySuffix == null ? String.valueOf(System.nanoTime()) : idempotencySuffix;
        String orderNo = "ORDTEST" + System.nanoTime();
        long orderId = jdbcTemplate.queryForObject("INSERT INTO \"order\" (order_no, user_id, total_amount,"
                        + " goods_amount, discount_amount, recipient_name, recipient_phone, recipient_address,"
                        + " status, idempotency_key, create_time, update_time)"
                        + " VALUES (?, ?, ?, ?, 0, '测试买家', '13800000000', '测试地址', 1, ?,"
                        + " CURRENT_TIMESTAMP, CURRENT_TIMESTAMP) RETURNING id",
                Long.class, orderNo, userId, PRICE.multiply(BigDecimal.valueOf(quantity)),
                PRICE.multiply(BigDecimal.valueOf(quantity)), "idem-" + suffix);
        long itemId = jdbcTemplate.queryForObject("INSERT INTO order_item (order_id, product_id, product_name,"
                        + " price, quantity, discount_amount, refunded_quantity, refunded_amount)"
                        + " VALUES (?, ?, '售后测试商品', ?, ?, 0, 0, 0) RETURNING id",
                Long.class, orderId, PRODUCT_ID, PRICE, quantity);
        String paymentNo = "PAYTEST" + System.nanoTime();
        jdbcTemplate.update("INSERT INTO payment (payment_no, order_id, user_id, provider, amount, status,"
                        + " channel_trade_no, idempotency_key, paid_time, expire_time, create_time, update_time)"
                        + " VALUES (?, ?, ?, 'MOCK', ?, 1, ?, ?, CURRENT_TIMESTAMP,"
                        + " CURRENT_TIMESTAMP + INTERVAL '30 minutes', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)",
                paymentNo, orderId, userId, PRICE.multiply(BigDecimal.valueOf(quantity)),
                "TRADE" + System.nanoTime(), "pay-" + suffix);
        // 直接构造已支付订单不会走真实下单扣库存，这里同步为“下单后库存”
        jdbcTemplate.update("UPDATE product SET stock = 100 - ? WHERE id = ?", quantity, PRODUCT_ID);
        assertThat(itemId).isPositive();
        return orderId;
    }

    private long orderItemId(long orderId) {
        return jdbcTemplate.queryForObject("SELECT id FROM order_item WHERE order_id = ? ORDER BY id LIMIT 1",
                Long.class, orderId);
    }

    private Map<String, Object> applyPayload(long orderId, int refundType,
                                              List<Map<String, Object>> items, String reason) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("orderId", orderId);
        payload.put("refundType", refundType);
        payload.put("items", items);
        payload.put("reason", reason);
        return payload;
    }

    private Map<String, Object> item(long itemId, int quantity) {
        Map<String, Object> item = new HashMap<>();
        item.put("orderItemId", itemId);
        item.put("quantity", quantity);
        return item;
    }

    private String apply(MockHttpSession session, Map<String, Object> payload) throws Exception {
        String response = mockMvc.perform(post("/api/refund/apply").session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(payload)))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8);
        JsonNode root = objectMapper.readTree(response);
        assertThat(root.path("data").path("status").asInt()).isZero();
        return root.path("data").path("refundNo").asText();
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
