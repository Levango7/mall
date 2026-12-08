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
import java.util.HashMap;
import java.util.Map;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** 换货/维修售后工单：申请校验、归属、唯一在途、管理员流转、取消与平台介入 */
@SpringBootTest
@AutoConfigureMockMvc
class AfterSaleTicketIntegrationTest {
    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private JdbcTemplate jdbcTemplate;
    @Autowired private UserService userService;
    @Autowired private UserMapper userMapper;

    @BeforeEach
    void cleanUp() {
        jdbcTemplate.execute(
                "TRUNCATE TABLE after_sale_ticket, refund, payment, \"order\", \"user\" "
                        + "RESTART IDENTITY CASCADE");
    }

    @Test
    void buyerCanApplyCancelAndReapplyTicket() throws Exception {
        User buyer = createUser("ticket-buyer", 0);
        MockHttpSession session = sessionFor(buyer);
        long orderId = createOrder(buyer.getId(), 2);
        long itemId = createOrderItem(orderId, 3, 1);

        String createdBody = createTicket(session, itemId, 3, 2, "收到商品后外壳有裂纹，希望换货")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value(0))
                .andExpect(jsonPath("$.data.statusText").value("待处理"))
                .andExpect(jsonPath("$.data.type").value(3))
                .andExpect(jsonPath("$.data.typeText").value("换货"))
                .andExpect(jsonPath("$.data.quantity").value(2))
                .andExpect(jsonPath("$.data.orderId").value(orderId))
                .andReturn().getResponse().getContentAsString();
        String ticketNo = ticketNoOf(createdBody);

        mockMvc.perform(get("/api/after-sale/tickets").param("orderId", String.valueOf(orderId))
                        .session(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(1))
                .andExpect(jsonPath("$.data[0].ticketNo").value(ticketNo));

        mockMvc.perform(post("/api/after-sale/tickets/{ticketNo}/cancel", ticketNo).session(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value(4))
                .andExpect(jsonPath("$.data.statusText").value("已取消"));

        // 取消后释放同一明细的申请资格
        createTicket(session, itemId, 4, 1, "按键失灵，申请维修")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.typeText").value("维修"));
    }

    @Test
    void createValidatesOwnershipStatusQuantityAndDuplicates() throws Exception {
        User buyer = createUser("ticket-owner", 0);
        User other = createUser("ticket-other", 0);
        MockHttpSession session = sessionFor(buyer);
        MockHttpSession otherSession = sessionFor(other);

        long paidOrderId = createOrder(buyer.getId(), 1);
        long paidItemId = createOrderItem(paidOrderId, 2, 0);
        createTicket(session, paidItemId, 3, 1, "未发货订单也想换货")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ORDER_STATUS_NOT_ALLOWED"));

        long orderId = createOrder(buyer.getId(), 3);
        long itemId = createOrderItem(orderId, 2, 0);

        createTicket(otherSession, itemId, 3, 1, "越权申请")
                .andExpect(status().isNotFound());

        mockMvc.perform(post("/api/after-sale/tickets").session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(ticketPayload(itemId, 1, 1, "类型不支持"))))
                .andExpect(status().isBadRequest());

        createTicket(session, itemId, 3, 3, "超过可售后数量")
                .andExpect(status().isBadRequest());

        createTicket(session, itemId, 3, 1, "商品存在质量问题")
                .andExpect(status().isOk());

        createTicket(session, itemId, 4, 1, "重复申请")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("AFTER_SALE_EXISTS"));
    }

    @Test
    void adminCanApproveAndCompleteTicket() throws Exception {
        User buyer = createUser("ticket-flow-buyer", 0);
        User admin = createUser("ticket-admin", 1);
        MockHttpSession buyerSession = sessionFor(buyer);
        MockHttpSession adminSession = sessionFor(admin);

        long orderId = createOrder(buyer.getId(), 2);
        long itemId = createOrderItem(orderId, 2, 0);
        String ticketNo = ticketNoOf(createTicket(buyerSession, itemId, 3, 1, "屏幕闪烁，申请换货")
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString());

        mockMvc.perform(post("/api/after-sale/tickets/{ticketNo}/approve", ticketNo).session(buyerSession))
                .andExpect(status().isForbidden());

        mockMvc.perform(post("/api/after-sale/tickets/{ticketNo}/approve", ticketNo).session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(payload("remark", "同意换货，请寄回"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value(1))
                .andExpect(jsonPath("$.data.auditRemark").value("同意换货，请寄回"));

        // 已同意后买家不可取消
        mockMvc.perform(post("/api/after-sale/tickets/{ticketNo}/cancel", ticketNo).session(buyerSession))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("AFTER_SALE_STATUS_CHANGED"));

        mockMvc.perform(post("/api/after-sale/tickets/{ticketNo}/complete", ticketNo).session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(payload("remark", "换货已完成"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value(3))
                .andExpect(jsonPath("$.data.statusText").value("已完成"))
                .andExpect(jsonPath("$.data.completeTime").isNotEmpty());

        mockMvc.perform(get("/api/after-sale/tickets/admin").session(adminSession)
                        .param("status", "3").param("page", "1").param("size", "10"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(1))
                .andExpect(jsonPath("$.data.items[0].ticketNo").value(ticketNo));

        // 管理员接口对普通买家不可用
        mockMvc.perform(get("/api/after-sale/tickets/admin").session(buyerSession))
                .andExpect(status().isForbidden());

        // 已完成释放占用，可再次申请
        createTicket(buyerSession, itemId, 4, 1, "换货后仍有异响，申请维修")
                .andExpect(status().isOk());
    }

    @Test
    void rejectedTicketSupportsOneTimePlatformIntervention() throws Exception {
        User buyer = createUser("ticket-reject-buyer", 0);
        User other = createUser("ticket-reject-other", 0);
        User admin = createUser("ticket-reject-admin", 1);
        MockHttpSession buyerSession = sessionFor(buyer);
        MockHttpSession adminSession = sessionFor(admin);

        long orderId = createOrder(buyer.getId(), 3);
        long itemId = createOrderItem(orderId, 1, 0);
        String ticketNo = ticketNoOf(createTicket(buyerSession, itemId, 4, 1, "电池鼓包，申请维修")
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString());

        mockMvc.perform(post("/api/after-sale/tickets/{ticketNo}/reject", ticketNo).session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(payload("remark", "人为损坏，不在保修范围"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value(2))
                .andExpect(jsonPath("$.data.statusText").value("已拒绝"));

        // 拒绝后不可再同意
        mockMvc.perform(post("/api/after-sale/tickets/{ticketNo}/approve", ticketNo).session(adminSession))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("AFTER_SALE_STATUS_CHANGED"));

        mockMvc.perform(post("/api/after-sale/tickets/{ticketNo}/intervene", ticketNo)
                        .session(sessionFor(other))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(payload("reason", "越权介入"))))
                .andExpect(status().isNotFound());

        mockMvc.perform(post("/api/after-sale/tickets/{ticketNo}/intervene", ticketNo).session(buyerSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(payload("reason", "商家拒绝后未协商一致"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.platformIntervened").value(true))
                .andExpect(jsonPath("$.data.platformReason").value("商家拒绝后未协商一致"));

        mockMvc.perform(post("/api/after-sale/tickets/{ticketNo}/intervene", ticketNo).session(buyerSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(payload("reason", "重复申请"))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("PLATFORM_INTERVENED"));

        // 平台介入原因必填
        long secondOrderId = createOrder(buyer.getId(), 2);
        long secondItemId = createOrderItem(secondOrderId, 1, 0);
        String secondTicket = ticketNoOf(createTicket(buyerSession, secondItemId, 3, 1, "申请换货")
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
        mockMvc.perform(post("/api/after-sale/tickets/{ticketNo}/intervene", secondTicket)
                        .session(buyerSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(payload("reason", "   "))))
                .andExpect(status().isBadRequest());

        mockMvc.perform(get("/api/after-sale/tickets/admin").session(adminSession)
                        .param("status", "2")
                        .param("keyword", ticketNo))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(1))
                .andExpect(jsonPath("$.data.items[0].platformIntervened").value(true));
    }

    private org.springframework.test.web.servlet.ResultActions createTicket(
            MockHttpSession session, long itemId, int type, int quantity, String reason) throws Exception {
        return mockMvc.perform(post("/api/after-sale/tickets").session(session)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(ticketPayload(itemId, type, quantity, reason))));
    }

    private Map<String, Object> ticketPayload(long itemId, int type, int quantity, String reason) {
        Map<String, Object> payload = new HashMap<>();
        payload.put("orderItemId", itemId);
        payload.put("type", type);
        payload.put("quantity", quantity);
        payload.put("reason", reason);
        return payload;
    }

    private Map<String, Object> payload(String key, String value) {
        Map<String, Object> payload = new HashMap<>();
        payload.put(key, value);
        return payload;
    }

    private String ticketNoOf(String body) {
        try {
            JsonNode root = objectMapper.readTree(body);
            return root.path("data").path("ticketNo").asText();
        } catch (Exception ex) {
            throw new IllegalStateException("无法解析工单号响应", ex);
        }
    }

    private long createOrder(Long userId, int status) {
        Long id = jdbcTemplate.queryForObject(
                "INSERT INTO \"order\" (order_no, user_id, total_amount, recipient_name, "
                        + "recipient_phone, recipient_address, status, create_time, update_time) "
                        + "VALUES (?, ?, ?, ?, ?, ?, ?, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP) RETURNING id",
                Long.class, "ASTICKETORDER" + System.nanoTime(), userId,
                new BigDecimal("99.00"), "张三", "13800000000", "测试收货地址", status);
        return id == null ? 0L : id;
    }

    private long createOrderItem(long orderId, int quantity, int refundedQuantity) {
        Long id = jdbcTemplate.queryForObject(
                "INSERT INTO order_item (order_id, product_id, product_name, price, quantity, "
                        + "sku_name, refunded_quantity) VALUES (?, 1, ?, ?, ?, ?, ?) RETURNING id",
                Long.class, orderId, "测试商品", new BigDecimal("49.50"), quantity,
                "默认规格", refundedQuantity);
        return id == null ? 0L : id;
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
