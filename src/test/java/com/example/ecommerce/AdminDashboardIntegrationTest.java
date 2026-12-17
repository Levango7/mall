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
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** 管理端经营概览：权限校验与多业务数据聚合 */
@SpringBootTest
@AutoConfigureMockMvc
class AdminDashboardIntegrationTest {
    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private JdbcTemplate jdbcTemplate;
    @Autowired private UserService userService;
    @Autowired private UserMapper userMapper;

    @BeforeEach
    void cleanUp() {
        // 保留种子商品与优惠券模板，清理交易与用户数据，确保汇总结果可精确断言
        jdbcTemplate.execute("TRUNCATE TABLE product_review, product_favorite, order_item, "
                + "\"order\", \"user\" RESTART IDENTITY CASCADE");
        jdbcTemplate.update("DELETE FROM product_sku WHERE product_id > 8");
        jdbcTemplate.update("DELETE FROM product_spec WHERE product_id > 8");
        jdbcTemplate.update("DELETE FROM product WHERE id > 8");
    }

    @Test
    void dashboardRequiresAdmin() throws Exception {
        mockMvc.perform(get("/api/admin/dashboard"))
                .andExpect(status().isUnauthorized());

        User buyer = createUser("dash-buyer");
        mockMvc.perform(get("/api/admin/dashboard").session(sessionFor(buyer)))
                .andExpect(status().isForbidden());
    }

    @Test
    void dashboardAggregatesOrdersProductsAfterSaleAndReviews() throws Exception {
        User admin = createAdmin("dash-admin");
        User buyer = createUser("dash-buyer");
        MockHttpSession adminSession = sessionFor(admin);

        long lowStockProductId = createProduct("经营概览低库存商品", 1, 1);
        long offSaleLowStockId = createProduct("经营概览下架商品", 0, 0);
        long normalProductId = createProduct("经营概览正常商品", 1, 60);
        assertThat(lowStockProductId).isPositive();
        assertThat(offSaleLowStockId).isPositive();
        assertThat(normalProductId).isPositive();

        long orderPendingShip1 = createOrder(buyer.getId(), 1, "100.00");
        long orderPendingShip2 = createOrder(buyer.getId(), 1, "200.00");
        long orderPendingPayment = createOrder(buyer.getId(), 0, "300.00");
        long orderShipped = createOrder(buyer.getId(), 2, "400.00");
        long orderCompleted = createOrder(buyer.getId(), 3, "500.00");
        long lastOrderId = createOrder(buyer.getId(), 4, "600.00");
        String lastOrderNo = jdbcTemplate.queryForObject(
                "SELECT order_no FROM \"order\" WHERE id = ?", String.class, lastOrderId);

        long item1 = createOrderItem(orderCompleted, lowStockProductId, "经营概览低库存商品", "100.00");
        long item2 = createOrderItem(orderCompleted, normalProductId, "经营概览正常商品", "200.00");
        long item3 = createOrderItem(orderCompleted, normalProductId, "经营概览正常商品", "300.00");

        // 评价：1 条展示未回复、1 条展示已回复、1 条已隐藏未回复
        createReview(buyer.getId(), orderCompleted, item1, lowStockProductId, 1, null);
        createReview(buyer.getId(), orderCompleted, item2, normalProductId, 1, "感谢支持");
        createReview(buyer.getId(), orderCompleted, item3, normalProductId, 0, null);

        // 售后工单：1 条待处理
        createTicket(orderCompleted, item1, buyer.getId(), 0);

        // 支付与退款：异常待处理 1 笔，退款待审批/退款中/待商家收货各 1 笔
        long payment1 = createPayment(orderPendingShip1, buyer.getId(), "DASHPAY001", 1, "100.00");
        long payment2 = createPayment(orderPendingShip2, buyer.getId(), "DASHPAY002", 1, "200.00");
        long payment3 = createPayment(orderPendingPayment, buyer.getId(), "DASHPAY003", 3, "300.00");
        long payment4 = createPayment(orderShipped, buyer.getId(), "DASHPAY004", 1, "400.00");
        createRefund(payment1, "DASHPAY001", orderPendingShip1, buyer.getId(), 0, "100.00");
        createRefund(payment2, "DASHPAY002", orderPendingShip2, buyer.getId(), 1, "200.00");
        createRefund(payment4, "DASHPAY004", orderShipped, buyer.getId(), 7, "400.00");
        assertThat(payment3).isPositive();

        String response = mockMvc.perform(get("/api/admin/dashboard").session(adminSession))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        JsonNode data = objectMapper.readTree(response).path("data");

        // 用户与商品统计
        assertThat(data.path("userTotal").asLong()).isEqualTo(2);
        long expectedProductTotal = queryLong("SELECT COUNT(*) FROM product");
        long expectedOnSale = queryLong("SELECT COUNT(*) FROM product WHERE status = 1");
        long expectedLowStock = queryLong(
                "SELECT COUNT(*) FROM product WHERE status = 1 AND stock <= 10");
        assertThat(data.path("productTotal").asLong()).isEqualTo(expectedProductTotal);
        assertThat(data.path("productOnSale").asLong()).isEqualTo(expectedOnSale);
        assertThat(data.path("productOffSale").asLong()).isEqualTo(expectedProductTotal - expectedOnSale);
        assertThat(data.path("lowStockThreshold").asInt()).isEqualTo(10);
        assertThat(data.path("lowStockCount").asLong()).isEqualTo(expectedLowStock);

        JsonNode lowStockProducts = data.path("lowStockProducts");
        assertThat(lowStockProducts.size()).isLessThanOrEqualTo(5);
        assertThat(lowStockProducts.size()).isPositive();
        boolean foundLowStock = false;
        boolean foundOffSale = false;
        int previousStock = Integer.MAX_VALUE;
        for (JsonNode item : lowStockProducts) {
            String name = item.path("name").asText();
            int stock = item.path("stock").asInt();
            assertThat(stock).isLessThanOrEqualTo(10);
            assertThat(stock).isLessThanOrEqualTo(previousStock);
            previousStock = stock;
            if ("经营概览低库存商品".equals(name)) {
                foundLowStock = true;
                assertThat(item.path("id").asLong()).isEqualTo(lowStockProductId);
            }
            if ("经营概览下架商品".equals(name)) {
                foundOffSale = true;
            }
        }
        assertThat(foundLowStock).isTrue();
        assertThat(foundOffSale).isFalse();

        // 订单状态统计与最近订单
        assertThat(data.path("orderTotal").asLong()).isEqualTo(6);
        assertThat(data.path("orderPendingPayment").asLong()).isEqualTo(1);
        assertThat(data.path("orderPendingShip").asLong()).isEqualTo(2);
        assertThat(data.path("orderShipped").asLong()).isEqualTo(1);
        assertThat(data.path("orderCompleted").asLong()).isEqualTo(1);
        assertThat(data.path("orderCancelled").asLong()).isEqualTo(1);
        assertThat(data.path("orderRefunded").asLong()).isZero();

        JsonNode recentOrders = data.path("recentOrders");
        assertThat(recentOrders.size()).isEqualTo(5);
        JsonNode firstOrder = recentOrders.get(0);
        assertThat(firstOrder.path("id").asLong()).isEqualTo(lastOrderId);
        assertThat(firstOrder.path("orderNo").asText()).isEqualTo(lastOrderNo);
        assertThat(firstOrder.path("username").asText()).isEqualTo(buyer.getUsername());
        assertThat(firstOrder.path("status").asInt()).isEqualTo(4);
        assertThat(firstOrder.path("totalAmount").decimalValue())
                .isEqualByComparingTo(new BigDecimal("600.00"));
        assertThat(firstOrder.path("createTime").asText()).isNotEmpty();

        // 售后、支付与评价统计
        assertThat(data.path("refundPendingAudit").asLong()).isEqualTo(1);
        assertThat(data.path("refundProcessing").asLong()).isEqualTo(1);
        assertThat(data.path("refundWaitingReceive").asLong()).isEqualTo(1);
        assertThat(data.path("ticketPending").asLong()).isEqualTo(1);
        assertThat(data.path("paymentAbnormalPending").asLong()).isEqualTo(1);
        assertThat(data.path("reviewTotal").asLong()).isEqualTo(3);
        assertThat(data.path("reviewHidden").asLong()).isEqualTo(1);
        assertThat(data.path("reviewUnreplied").asLong()).isEqualTo(1);
    }

    private long queryLong(String sql) {
        Long value = jdbcTemplate.queryForObject(sql, Long.class);
        return value == null ? 0L : value;
    }

    private long createProduct(String name, int status, int stock) {
        Long id = jdbcTemplate.queryForObject(
                "INSERT INTO product (name, description, price, stock, image, category_id, status, "
                        + "create_time, update_time) VALUES (?, ?, ?, ?, ?, 1, ?, CURRENT_TIMESTAMP, "
                        + "CURRENT_TIMESTAMP) RETURNING id",
                Long.class, name, name + "描述", new BigDecimal("88.00"), stock,
                "images/products/iphone-14-pro.svg", status);
        return id == null ? 0L : id;
    }

    private long createOrder(Long userId, int status, String amount) {
        Long id = jdbcTemplate.queryForObject(
                "INSERT INTO \"order\" (order_no, user_id, total_amount, recipient_name, "
                        + "recipient_phone, recipient_address, status, create_time, update_time) "
                        + "VALUES (?, ?, ?, ?, ?, ?, ?, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP) "
                        + "RETURNING id",
                Long.class, "ORDDASH" + System.nanoTime(), userId, new BigDecimal(amount),
                "概览买家", "13800000022", "经营概览测试地址", status);
        return id == null ? 0L : id;
    }

    private long createOrderItem(long orderId, long productId, String productName, String price) {
        Long id = jdbcTemplate.queryForObject(
                "INSERT INTO order_item (order_id, product_id, product_name, sku_name, price, quantity) "
                        + "VALUES (?, ?, ?, '默认规格', ?, 1) RETURNING id",
                Long.class, orderId, productId, productName, new BigDecimal(price));
        return id == null ? 0L : id;
    }

    private void createReview(Long userId, long orderId, long orderItemId, long productId,
                              int status, String replyContent) {
        jdbcTemplate.update(
                "INSERT INTO product_review (user_id, order_id, order_item_id, product_id, rating, "
                        + "content, anonymous, status, create_time, update_time, reply_content, reply_time) "
                        + "VALUES (?, ?, ?, ?, 5, ?, FALSE, ?, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, ?, "
                        + "CASE WHEN ?::varchar IS NULL THEN NULL ELSE CURRENT_TIMESTAMP END)",
                userId, orderId, orderItemId, productId, "经营概览测试评价-" + orderItemId,
                status, replyContent, replyContent);
    }

    private void createTicket(long orderId, long orderItemId, long userId, int status) {
        jdbcTemplate.update(
                "INSERT INTO after_sale_ticket (ticket_no, order_id, order_item_id, user_id, "
                        + "ticket_type, quantity, reason, status, create_time, update_time) "
                        + "VALUES (?, ?, ?, ?, 3, 1, '经营概览测试工单', ?, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)",
                "TICKETDASH" + System.nanoTime(), orderId, orderItemId, userId, status);
    }

    private long createPayment(long orderId, long userId, String paymentNo, int status, String amount) {
        Long id = jdbcTemplate.queryForObject(
                "INSERT INTO payment (payment_no, order_id, user_id, provider, amount, status, "
                        + "idempotency_key, create_time, update_time) "
                        + "VALUES (?, ?, ?, 'MOCK', ?, ?, ?, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP) "
                        + "RETURNING id",
                Long.class, paymentNo, orderId, userId, new BigDecimal(amount),
                status, "dash-pay-" + UUID.randomUUID());
        return id == null ? 0L : id;
    }

    private void createRefund(long paymentId, String paymentNo, long orderId, long userId,
                              int status, String amount) {
        jdbcTemplate.update(
                "INSERT INTO refund (refund_no, payment_id, payment_no, order_id, user_id, provider, "
                        + "amount, status, apply_time, create_time, update_time) "
                        + "VALUES (?, ?, ?, ?, ?, 'MOCK', ?, ?, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, "
                        + "CURRENT_TIMESTAMP)",
                "REFDASH" + System.nanoTime(), paymentId, paymentNo, orderId, userId,
                new BigDecimal(amount), status);
    }

    private User createUser(String prefix) {
        String username = prefix + "-" + UUID.randomUUID().toString().substring(0, 8);
        User user = new User();
        user.setUsername(username);
        user.setPassword("Secret123");
        user.setEmail(username + "@example.com");
        user.setPhone("13800000022");
        user.setAddress("经营概览测试地址");
        userService.register(user);
        return userMapper.findByUsername(username);
    }

    private User createAdmin(String prefix) {
        User user = createUser(prefix);
        jdbcTemplate.update("UPDATE \"user\" SET role = 1 WHERE id = ?", user.getId());
        return userMapper.findByUsername(user.getUsername());
    }

    private MockHttpSession sessionFor(User user) {
        MockHttpSession session = new MockHttpSession();
        session.setAttribute(CurrentUser.SESSION_KEY, user);
        return session;
    }
}
