package com.example.ecommerce;

import com.example.ecommerce.common.CurrentUser;
import com.example.ecommerce.entity.User;
import com.example.ecommerce.mapper.UserMapper;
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
import java.util.HashMap;
import java.util.Map;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** 商品评价与收藏夹：完成订单评价、唯一性、权限隔离与收藏幂等 */
@SpringBootTest
@AutoConfigureMockMvc
class ProductReviewFavoriteIntegrationTest {
    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private JdbcTemplate jdbcTemplate;
    @Autowired private UserService userService;
    @Autowired private UserMapper userMapper;

    @BeforeEach
    void cleanUp() {
        // 保留 V2 种子商品（id 1-8），避免影响依赖种子数据的其他测试类；
        // 测试自建商品 id > 8，会由其它测试类的清理逻辑统一删除。
        jdbcTemplate.execute("TRUNCATE TABLE product_review, product_favorite, order_item, "
                + "\"order\", \"user\" RESTART IDENTITY CASCADE");
    }

    @Test
    void completedOrderItemCanBeReviewedOnceAndAppearsInProductAndOrder() throws Exception {
        User user = createUser("review-owner");
        MockHttpSession session = sessionFor(user);
        long productId = createProduct("评价商品", 1, 10);
        long orderId = createOrder(user.getId(), 3);
        long itemId = createOrderItem(orderId, productId, "评价商品", 2, 0);

        mockMvc.perform(post("/api/review").session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                reviewPayload(itemId, 5, "很好用，物流也快"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.rating").value(5))
                .andExpect(jsonPath("$.data.displayName").value("r***"));

        // 商品评价列表公开可见，返回平均分与总数
        mockMvc.perform(get("/api/review/product/{productId}", productId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.reviewCount").value(1))
                .andExpect(jsonPath("$.data.averageRating").value(5.0))
                .andExpect(jsonPath("$.data.items[0].content").value("很好用，物流也快"))
                .andExpect(jsonPath("$.data.items[0].displayName").value("r***"));

        // 订单明细回传已评价标记，前端据此展示“已评价”
        mockMvc.perform(get("/api/order/detail/{id}", orderId).session(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items[0].reviewed").value(true))
                .andExpect(jsonPath("$.data.items[0].reviewId").isNumber());

        // 同一订单明细不能重复评价
        mockMvc.perform(post("/api/review").session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                reviewPayload(itemId, 4, "重复评价"))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("REVIEW_EXISTS"));
    }

    @Test
    void reviewRequiresCompletedOrderAndOwnership() throws Exception {
        User owner = createUser("review-owner-2");
        User other = createUser("review-other");
        MockHttpSession ownerSession = sessionFor(owner);
        MockHttpSession otherSession = sessionFor(other);
        long productId = createProduct("待评价商品", 1, 10);
        long orderId = createOrder(owner.getId(), 0);
        long itemId = createOrderItem(orderId, productId, "待评价商品", 1, 0);

        // 未完成订单不可评价
        mockMvc.perform(post("/api/review").session(ownerSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                reviewPayload(itemId, 5, "还没完成就评价"))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ORDER_NOT_COMPLETED"));

        jdbcTemplate.update("UPDATE \"order\" SET status = 3 WHERE id = ?", orderId);

        // 他人订单明细不可见
        mockMvc.perform(post("/api/review").session(otherSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                reviewPayload(itemId, 5, "越权评价"))))
                .andExpect(status().isNotFound());

        // 评分与内容由服务端校验
        mockMvc.perform(post("/api/review").session(ownerSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                reviewPayload(itemId, 6, "评分超出范围"))))
                .andExpect(status().isBadRequest());
        mockMvc.perform(post("/api/review").session(ownerSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                reviewPayload(itemId, 5, "   "))))
                .andExpect(status().isBadRequest());

        // 未登录不可评价
        mockMvc.perform(post("/api/review")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                reviewPayload(itemId, 5, "未登录评价"))))
                .andExpect(status().isUnauthorized());

        // 全额退款的明细不可评价
        long refundedOrderId = createOrder(owner.getId(), 3);
        long refundedItemId = createOrderItem(refundedOrderId, productId, "已退款商品", 1, 1);
        mockMvc.perform(post("/api/review").session(ownerSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                reviewPayload(refundedItemId, 5, "退款后评价"))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("REVIEW_NOT_ALLOWED"));
    }

    @Test
    void favoritesSupportIdempotentAddStatusListAndRemove() throws Exception {
        User user = createUser("favorite-owner");
        User other = createUser("favorite-other");
        MockHttpSession session = sessionFor(user);
        MockHttpSession otherSession = sessionFor(other);
        long favoriteProductId = createProduct("收藏商品", 1, 5);
        long offShelfProductId = createProduct("下架商品", 0, 5);

        mockMvc.perform(get("/api/favorite/page"))
                .andExpect(status().isUnauthorized());

        // 重复收藏幂等
        mockMvc.perform(post("/api/favorite/{productId}", favoriteProductId).session(session))
                .andExpect(status().isOk());
        mockMvc.perform(post("/api/favorite/{productId}", favoriteProductId).session(session))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/favorite/status/{productId}", favoriteProductId).session(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data").value(true));

        mockMvc.perform(get("/api/favorite/page").session(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(1))
                .andExpect(jsonPath("$.data.items[0].productId").value((int) favoriteProductId))
                .andExpect(jsonPath("$.data.items[0].name").value("收藏商品"));

        // 收藏仅本人可见
        mockMvc.perform(get("/api/favorite/page").session(otherSession))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(0));

        // 下架商品不可新增收藏
        mockMvc.perform(post("/api/favorite/{productId}", offShelfProductId).session(session))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("PRODUCT_UNAVAILABLE"));
        mockMvc.perform(post("/api/favorite/{productId}", 999999L).session(session))
                .andExpect(status().isNotFound());

        // 取消收藏幂等，再次取消也返回成功
        mockMvc.perform(delete("/api/favorite/{productId}", favoriteProductId).session(session))
                .andExpect(status().isOk());
        mockMvc.perform(delete("/api/favorite/{productId}", favoriteProductId).session(session))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/favorite/status/{productId}", favoriteProductId).session(session))
                .andExpect(jsonPath("$.data").value(false));
        mockMvc.perform(get("/api/favorite/page").session(session))
                .andExpect(jsonPath("$.data.total").value(0));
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
                Long.class, "ORDTEST" + System.nanoTime(), userId, new BigDecimal("99.00"),
                "张三", "13800000000", "测试收货地址", status);
        return id == null ? 0L : id;
    }

    private long createOrderItem(long orderId, long productId, String productName,
                                 int quantity, int refundedQuantity) {
        Long id = jdbcTemplate.queryForObject(
                "INSERT INTO order_item (order_id, product_id, product_name, price, quantity) "
                        + "VALUES (?, ?, ?, ?, ?) RETURNING id",
                Long.class, orderId, productId, productName, new BigDecimal("99.00"), quantity);
        if (refundedQuantity > 0) {
            jdbcTemplate.update("UPDATE order_item SET refunded_quantity = ? WHERE id = ?",
                    refundedQuantity, id);
        }
        return id == null ? 0L : id;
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
}
