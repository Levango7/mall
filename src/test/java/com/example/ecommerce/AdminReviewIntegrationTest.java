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
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** 管理端商品评价：权限、分页筛选、隐藏/恢复与公开评分联动 */
@SpringBootTest
@AutoConfigureMockMvc
class AdminReviewIntegrationTest {
    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private JdbcTemplate jdbcTemplate;
    @Autowired private UserService userService;
    @Autowired private UserMapper userMapper;

    @BeforeEach
    void cleanUp() {
        // 保留 V2 种子商品（id 1-8），只清理评价与测试自建订单用户数据
        jdbcTemplate.execute("TRUNCATE TABLE product_review, product_favorite, order_item, "
                + "\"order\", \"user\" RESTART IDENTITY CASCADE");
        jdbcTemplate.update("DELETE FROM product_sku WHERE product_id > 8");
        jdbcTemplate.update("DELETE FROM product_spec WHERE product_id > 8");
        jdbcTemplate.update("DELETE FROM product WHERE id > 8");
    }

    @Test
    void adminListsFiltersAndHidesReviewThenRestoresVisibility() throws Exception {
        User admin = createAdmin("review-admin");
        User buyer = createUser("review-buyer");
        MockHttpSession adminSession = sessionFor(admin);
        MockHttpSession buyerSession = sessionFor(buyer);
        long productId = createProduct("管理评价商品", 1, 10);
        long orderId = createOrder(buyer.getId(), 3);
        long itemId = createOrderItem(orderId, productId, "管理评价商品", "黑色 / 128G", 1, 0);
        String orderNo = jdbcTemplate.queryForObject(
                "SELECT order_no FROM \"order\" WHERE id = ?", String.class, orderId);

        Map<String, Object> payload = reviewPayload(itemId, 4, "  手柄手感很好，续航也不错  ");
        payload.put("anonymous", true);
        JsonNode created = createReview(buyerSession, payload);
        long reviewId = created.path("id").asLong();

        // 未登录与普通用户不可访问管理接口
        mockMvc.perform(get("/api/admin/review/page"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/admin/review/page").session(buyerSession))
                .andExpect(status().isForbidden());
        mockMvc.perform(put("/api/admin/review/{id}/status", reviewId)
                        .session(buyerSession).param("status", "0"))
                .andExpect(status().isForbidden());

        // 管理员列表返回真实用户名、商品、订单与规格快照
        mockMvc.perform(get("/api/admin/review/page").session(adminSession))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(1))
                .andExpect(jsonPath("$.data.items[0].id").value(reviewId))
                .andExpect(jsonPath("$.data.items[0].productId").value((int) productId))
                .andExpect(jsonPath("$.data.items[0].productName").value("管理评价商品"))
                .andExpect(jsonPath("$.data.items[0].orderId").value((int) orderId))
                .andExpect(jsonPath("$.data.items[0].orderNo").value(orderNo))
                .andExpect(jsonPath("$.data.items[0].skuName").value("黑色 / 128G"))
                .andExpect(jsonPath("$.data.items[0].username").value(buyer.getUsername()))
                .andExpect(jsonPath("$.data.items[0].anonymous").value(true))
                .andExpect(jsonPath("$.data.items[0].rating").value(4))
                .andExpect(jsonPath("$.data.items[0].content").value("手柄手感很好，续航也不错"))
                .andExpect(jsonPath("$.data.items[0].status").value(1));

        // 按状态、商品、评价内容、用户名、商品名和订单号筛选
        mockMvc.perform(get("/api/admin/review/page").session(adminSession).param("status", "0"))
                .andExpect(jsonPath("$.data.total").value(0));
        mockMvc.perform(get("/api/admin/review/page").session(adminSession).param("status", "1"))
                .andExpect(jsonPath("$.data.total").value(1));
        mockMvc.perform(get("/api/admin/review/page").session(adminSession)
                        .param("productId", String.valueOf(productId)))
                .andExpect(jsonPath("$.data.total").value(1));
        mockMvc.perform(get("/api/admin/review/page").session(adminSession).param("keyword", "续航"))
                .andExpect(jsonPath("$.data.total").value(1));
        mockMvc.perform(get("/api/admin/review/page").session(adminSession)
                        .param("keyword", buyer.getUsername()))
                .andExpect(jsonPath("$.data.total").value(1));
        mockMvc.perform(get("/api/admin/review/page").session(adminSession).param("keyword", "管理评价商品"))
                .andExpect(jsonPath("$.data.total").value(1));
        mockMvc.perform(get("/api/admin/review/page").session(adminSession).param("keyword", orderNo))
                .andExpect(jsonPath("$.data.total").value(1));
        mockMvc.perform(get("/api/admin/review/page").session(adminSession).param("keyword", "不存在的关键字"))
                .andExpect(jsonPath("$.data.total").value(0));

        // 隐藏评价后不再出现在公开列表与评分中
        mockMvc.perform(put("/api/admin/review/{id}/status", reviewId)
                        .session(adminSession).param("status", "0"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value(0))
                .andExpect(jsonPath("$.data.username").value(buyer.getUsername()));

        mockMvc.perform(get("/api/review/product/{productId}", productId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.reviewCount").value(0))
                .andExpect(jsonPath("$.data.items.length()").value(0))
                .andExpect(jsonPath("$.data.averageRating").value(0));

        mockMvc.perform(get("/api/admin/review/page").session(adminSession).param("status", "0"))
                .andExpect(jsonPath("$.data.total").value(1))
                .andExpect(jsonPath("$.data.items[0].id").value(reviewId))
                .andExpect(jsonPath("$.data.items[0].status").value(0));

        // 隐藏不等于删除：同一订单明细仍不可重复评价
        mockMvc.perform(post("/api/review").session(buyerSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(reviewPayload(itemId, 5, "重复评价"))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("REVIEW_EXISTS"));

        // 恢复展示后重新计入公开列表与平均分
        mockMvc.perform(put("/api/admin/review/{id}/status", reviewId)
                        .session(adminSession).param("status", "1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value(1));

        mockMvc.perform(get("/api/review/product/{productId}", productId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.reviewCount").value(1))
                .andExpect(jsonPath("$.data.averageRating").value(4.0))
                .andExpect(jsonPath("$.data.items[0].content").value("手柄手感很好，续航也不错"));
    }

    @Test
    void adminReviewPaginationAndParameterValidationWork() throws Exception {
        User admin = createAdmin("review-admin-page");
        MockHttpSession adminSession = sessionFor(admin);
        long firstProductId = createProduct("分页商品一", 1, 10);
        long secondProductId = createProduct("分页商品二", 1, 10);
        createReviewForNewBuyer("review-page-a", firstProductId, 5, "第一条评价");
        createReviewForNewBuyer("review-page-b", firstProductId, 3, "第二条评价");
        createReviewForNewBuyer("review-page-c", secondProductId, 4, "第三条评价");

        mockMvc.perform(get("/api/admin/review/page").session(adminSession)
                        .param("page", "1").param("size", "2"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(3))
                .andExpect(jsonPath("$.data.totalPages").value(2))
                .andExpect(jsonPath("$.data.items.length()").value(2));
        mockMvc.perform(get("/api/admin/review/page").session(adminSession)
                        .param("page", "2").param("size", "2"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items.length()").value(1));
        mockMvc.perform(get("/api/admin/review/page").session(adminSession)
                        .param("productId", String.valueOf(secondProductId)))
                .andExpect(jsonPath("$.data.total").value(1))
                .andExpect(jsonPath("$.data.items[0].content").value("第三条评价"));

        // 参数边界校验
        mockMvc.perform(get("/api/admin/review/page").session(adminSession).param("page", "0"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/admin/review/page").session(adminSession).param("size", "0"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/admin/review/page").session(adminSession).param("size", "51"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/admin/review/page").session(adminSession).param("status", "2"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/admin/review/page").session(adminSession).param("productId", "0"))
                .andExpect(status().isBadRequest());
        StringBuilder longKeyword = new StringBuilder();
        for (int i = 0; i < 65; i++) {
            longKeyword.append('评');
        }
        mockMvc.perform(get("/api/admin/review/page").session(adminSession)
                        .param("keyword", longKeyword.toString()))
                .andExpect(status().isBadRequest());

        Long reviewId = jdbcTemplate.queryForObject(
                "SELECT id FROM product_review ORDER BY id LIMIT 1", Long.class);
        mockMvc.perform(put("/api/admin/review/{id}/status", reviewId)
                        .session(adminSession).param("status", "2"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(put("/api/admin/review/{id}/status", 99999999L)
                        .session(adminSession).param("status", "0"))
                .andExpect(status().isNotFound());
        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM product_review WHERE status = 0", Integer.class)).isZero();
    }

    @Test
    void adminRepliesToReviewAndPublicDetailShowsReply() throws Exception {
        User admin = createAdmin("reply-admin");
        User buyer = createUser("reply-buyer");
        MockHttpSession adminSession = sessionFor(admin);
        MockHttpSession buyerSession = sessionFor(buyer);
        long productId = createProduct("回复验证商品", 1, 10);
        long orderId = createOrder(buyer.getId(), 3);
        long itemId = createOrderItem(orderId, productId, "回复验证商品", null, 1, 0);
        long reviewId = createReview(buyerSession, reviewPayload(itemId, 5, "质量很好"))
                .path("id").asLong();

        // 未登录与普通用户不可回复
        mockMvc.perform(put("/api/admin/review/{id}/reply", reviewId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"replyContent\":\"未登录回复\"}"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(put("/api/admin/review/{id}/reply", reviewId)
                        .session(buyerSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"replyContent\":\"越权回复\"}"))
                .andExpect(status().isForbidden());

        // 管理员新增回复：内容去空格，管理端与公开列表均返回回复
        mockMvc.perform(put("/api/admin/review/{id}/reply", reviewId)
                        .session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"replyContent\":\"  感谢支持，欢迎再次购买  \"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.replyContent").value("感谢支持，欢迎再次购买"))
                .andExpect(jsonPath("$.data.replyTime").isNotEmpty());
        mockMvc.perform(get("/api/admin/review/page").session(adminSession))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items[0].replyContent").value("感谢支持，欢迎再次购买"));
        mockMvc.perform(get("/api/review/product/{productId}", productId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items[0].replyContent").value("感谢支持，欢迎再次购买"))
                .andExpect(jsonPath("$.data.items[0].replyTime").isNotEmpty());

        // 修改回复后公开列表同步更新
        mockMvc.perform(put("/api/admin/review/{id}/reply", reviewId)
                        .session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"replyContent\":\"已为您登记售后，请注意查收\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.replyContent").value("已为您登记售后，请注意查收"));
        mockMvc.perform(get("/api/review/product/{productId}", productId))
                .andExpect(jsonPath("$.data.items[0].replyContent").value("已为您登记售后，请注意查收"));

        // 空内容表示清除回复
        mockMvc.perform(put("/api/admin/review/{id}/reply", reviewId)
                        .session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"replyContent\":\"   \"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.replyContent").isEmpty())
                .andExpect(jsonPath("$.data.replyTime").isEmpty());
        mockMvc.perform(get("/api/review/product/{productId}", productId))
                .andExpect(jsonPath("$.data.items[0].replyContent").isEmpty())
                .andExpect(jsonPath("$.data.items[0].replyTime").isEmpty());
    }

    @Test
    void adminReplyValidatesLengthAndMissingReview() throws Exception {
        User admin = createAdmin("reply-validate-admin");
        User buyer = createUser("reply-validate-buyer");
        MockHttpSession adminSession = sessionFor(admin);
        long productId = createProduct("回复校验商品", 1, 10);
        long orderId = createOrder(buyer.getId(), 3);
        long itemId = createOrderItem(orderId, productId, "回复校验商品", null, 1, 0);
        long reviewId = createReview(sessionFor(buyer), reviewPayload(itemId, 4, "回复校验评价"))
                .path("id").asLong();

        // 未回复时字段为空
        mockMvc.perform(get("/api/admin/review/page").session(adminSession))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items[0].replyContent").isEmpty());

        // 300 字边界允许保存
        StringBuilder exactlyLimit = new StringBuilder();
        for (int i = 0; i < 300; i++) {
            exactlyLimit.append('回');
        }
        Map<String, Object> boundary = new HashMap<>();
        boundary.put("replyContent", exactlyLimit.toString());
        mockMvc.perform(put("/api/admin/review/{id}/reply", reviewId)
                        .session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(boundary)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.replyContent").value(exactlyLimit.toString()));

        // 超过 300 字被拒绝且原回复保持不变
        StringBuilder tooLong = new StringBuilder();
        for (int i = 0; i < 301; i++) {
            tooLong.append('回');
        }
        Map<String, Object> oversize = new HashMap<>();
        oversize.put("replyContent", tooLong.toString());
        mockMvc.perform(put("/api/admin/review/{id}/reply", reviewId)
                        .session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(oversize)))
                .andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/admin/review/page").session(adminSession))
                .andExpect(jsonPath("$.data.items[0].replyContent").value(exactlyLimit.toString()));

        // 评价不存在返回 404
        mockMvc.perform(put("/api/admin/review/{id}/reply", 99999999L)
                        .session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"replyContent\":\"回复\"}"))
                .andExpect(status().isNotFound());
    }

    private JsonNode createReview(MockHttpSession session, Map<String, Object> payload) throws Exception {
        String response = mockMvc.perform(post("/api/review").session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(payload)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.id").isNumber())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        return objectMapper.readTree(response).path("data");
    }

    private void createReviewForNewBuyer(String prefix, long productId, int rating, String content)
            throws Exception {
        User buyer = createUser(prefix);
        long orderId = createOrder(buyer.getId(), 3);
        long itemId = createOrderItem(orderId, productId, "分页商品", null, 1, 0);
        createReview(sessionFor(buyer), reviewPayload(itemId, rating, content));
    }

    private Map<String, Object> reviewPayload(long orderItemId, int rating, String content) {
        Map<String, Object> payload = new HashMap<>();
        payload.put("orderItemId", orderItemId);
        payload.put("rating", rating);
        payload.put("content", content);
        payload.put("anonymous", false);
        return payload;
    }

    private long createProduct(String name, int status, int stock) {
        Long id = jdbcTemplate.queryForObject(
                "INSERT INTO product (name, description, price, stock, image, category_id, status, "
                        + "create_time, update_time) VALUES (?, ?, ?, ?, ?, 1, ?, CURRENT_TIMESTAMP, "
                        + "CURRENT_TIMESTAMP) RETURNING id",
                Long.class, name, name + "描述", new BigDecimal("99.00"), stock,
                "images/products/iphone-14-pro.svg", status);
        return id == null ? 0L : id;
    }

    private long createOrder(Long userId, int status) {
        Long id = jdbcTemplate.queryForObject(
                "INSERT INTO \"order\" (order_no, user_id, total_amount, recipient_name, "
                        + "recipient_phone, recipient_address, status, create_time, update_time) "
                        + "VALUES (?, ?, ?, ?, ?, ?, ?, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP) "
                        + "RETURNING id",
                Long.class, "ORDREV" + System.nanoTime(), userId, new BigDecimal("99.00"),
                "张三", "13800000000", "测试收货地址", status);
        return id == null ? 0L : id;
    }

    private long createOrderItem(long orderId, long productId, String productName,
                                 String skuName, int quantity, int refundedQuantity) {
        Long id = jdbcTemplate.queryForObject(
                "INSERT INTO order_item (order_id, product_id, product_name, sku_name, price, quantity) "
                        + "VALUES (?, ?, ?, ?, ?, ?) RETURNING id",
                Long.class, orderId, productId, productName, skuName,
                new BigDecimal("99.00"), quantity);
        if (refundedQuantity > 0) {
            jdbcTemplate.update("UPDATE order_item SET refunded_quantity = ? WHERE id = ?",
                    refundedQuantity, id);
        }
        return id == null ? 0L : id;
    }

    private User createUser(String prefix) {
        String username = prefix + "-" + UUID.randomUUID().toString().substring(0, 8);
        User user = new User();
        user.setUsername(username);
        user.setPassword("Secret123");
        user.setEmail(username + "@example.com");
        user.setPhone("13800000000");
        user.setAddress("测试地址");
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
