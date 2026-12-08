package com.example.ecommerce;

import com.example.ecommerce.common.CurrentUser;
import com.example.ecommerce.entity.User;
import com.example.ecommerce.mapper.UserMapper;
import com.example.ecommerce.service.UserService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.util.Date;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** 订单物流轨迹：发货后可见、完成签收、归属校验与管理员可见 */
@SpringBootTest
@AutoConfigureMockMvc
class LogisticsIntegrationTest {
    @Autowired private MockMvc mockMvc;
    @Autowired private JdbcTemplate jdbcTemplate;
    @Autowired private UserService userService;
    @Autowired private UserMapper userMapper;

    @BeforeEach
    void cleanUp() {
        jdbcTemplate.execute("TRUNCATE TABLE order_item, \"order\", \"user\" RESTART IDENTITY CASCADE");
    }

    @Test
    void shippedOrderExposesLogisticsTimeline() throws Exception {
        User user = createUser("logistics-owner", 0);
        MockHttpSession session = sessionFor(user);
        long orderId = createOrder(user.getId(), 2, "SF123456789",
                new Date(System.currentTimeMillis() - 30L * 3600_000L), null);

        mockMvc.perform(get("/api/logistics/{orderId}", orderId).session(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.shippingNo").value("SF123456789"))
                .andExpect(jsonPath("$.data.currentStatus").value("派送中"))
                .andExpect(jsonPath("$.data.traces.length()").value(3))
                .andExpect(jsonPath("$.data.traces[0].status").value("已揽收"))
                .andExpect(jsonPath("$.data.traces[2].status").value("派送中"));
    }

    @Test
    void completedOrderIncludesSignedTrace() throws Exception {
        User user = createUser("logistics-completed", 0);
        MockHttpSession session = sessionFor(user);
        long orderId = createOrder(user.getId(), 3, "YT987654321",
                new Date(System.currentTimeMillis() - 60L * 3600_000L),
                new Date(System.currentTimeMillis() - 2L * 3600_000L));

        mockMvc.perform(get("/api/logistics/{orderId}", orderId).session(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.currentStatus").value("已签收"))
                .andExpect(jsonPath("$.data.traces.length()").value(4))
                .andExpect(jsonPath("$.data.traces[3].status").value("已签收"));
    }

    @Test
    void logisticsChecksOwnershipShippingAndAdminAccess() throws Exception {
        User owner = createUser("logistics-owner-2", 0);
        User other = createUser("logistics-other", 0);
        User admin = createUser("logistics-admin", 1);
        MockHttpSession ownerSession = sessionFor(owner);
        MockHttpSession otherSession = sessionFor(other);
        MockHttpSession adminSession = sessionFor(admin);

        long shippedOrderId = createOrder(owner.getId(), 2, "JD0001",
                new Date(System.currentTimeMillis() - 10L * 3600_000L), null);
        long notShippedOrderId = createOrder(owner.getId(), 1, null, null, null);

        mockMvc.perform(get("/api/logistics/{orderId}", shippedOrderId).session(otherSession))
                .andExpect(status().isNotFound());
        mockMvc.perform(get("/api/logistics/{orderId}", shippedOrderId))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/logistics/{orderId}", shippedOrderId).session(adminSession))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.orderId").value((int) shippedOrderId));
        mockMvc.perform(get("/api/logistics/{orderId}", notShippedOrderId).session(ownerSession))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ORDER_NOT_SHIPPED"));
    }

    private long createOrder(Long userId, int status, String shippingNo,
                             Date shipTime, Date completeTime) {
        Long id = jdbcTemplate.queryForObject(
                "INSERT INTO \"order\" (order_no, user_id, total_amount, recipient_name, "
                        + "recipient_phone, recipient_address, status, shipping_company, shipping_no, "
                        + "ship_time, complete_time, create_time, update_time) "
                        + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP) "
                        + "RETURNING id",
                Long.class, "LOGTEST" + System.nanoTime(), userId, new BigDecimal("99.00"),
                "张三", "13800000000", "测试收货地址", status,
                shippingNo == null ? null : "顺丰速运", shippingNo,
                shipTime == null ? null : new Timestamp(shipTime.getTime()),
                completeTime == null ? null : new Timestamp(completeTime.getTime()));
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
