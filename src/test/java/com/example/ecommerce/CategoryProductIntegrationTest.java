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

import java.util.HashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** P1：分类字典与商品分页搜索 */
@SpringBootTest
@AutoConfigureMockMvc
class CategoryProductIntegrationTest {
    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private JdbcTemplate jdbcTemplate;
    @Autowired private UserService userService;
    @Autowired private UserMapper userMapper;

    @BeforeEach
    void cleanUp() {
        jdbcTemplate.execute("TRUNCATE TABLE user_address, coupon_event_log, user_coupon, coupon_scope,"
                + " coupon_template, payment_notify_log, payment, refund, order_item, \"order\", cart, \"user\""
                + " RESTART IDENTITY CASCADE");
        // 清理测试创建的多规格商品及其规格数据，避免外键阻塞商品删除
        jdbcTemplate.update("DELETE FROM product_sku WHERE product_id > 8");
        jdbcTemplate.update("DELETE FROM product_spec WHERE product_id > 8");
        jdbcTemplate.update("DELETE FROM product WHERE id > 8");
        jdbcTemplate.update("DELETE FROM category WHERE id > 5");
        jdbcTemplate.update("UPDATE product SET status = 1 WHERE id <= 8");
    }

    @Test
    void publicCategoryListReturnsSeededCategories() throws Exception {
        mockMvc.perform(get("/api/category/list"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(5))
                .andExpect(jsonPath("$.data[0].name").value("手机数码"))
                .andExpect(jsonPath("$.data[0].productCount").doesNotExist())
                .andExpect(jsonPath("$.data[4].name").value("智能穿戴"));
    }

    @Test
    void adminCategoryCrudRequiresAdminAndProtectsCategoriesInUse() throws Exception {
        MockHttpSession adminSession = adminSession("category-admin");
        MockHttpSession userSession = sessionFor(createUser("category-buyer"));

        mockMvc.perform(get("/api/category/admin/list"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/category/admin/list").session(userSession))
                .andExpect(status().isForbidden());

        Map<String, Object> payload = new HashMap<>();
        payload.put("name", "测试分类A");
        payload.put("sortNo", 99);
        String response = mockMvc.perform(post("/api/category/add").session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(payload)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.name").value("测试分类A"))
                .andExpect(jsonPath("$.data.status").value(1))
                .andReturn().getResponse().getContentAsString();
        long categoryId = objectMapper.readTree(response).path("data").path("id").asLong();

        mockMvc.perform(post("/api/category/add").session(userSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(payload)))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/api/category/add").session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(payload)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CATEGORY_NAME_EXISTS"));

        payload.put("name", "测试分类A-改");
        payload.put("status", 0);
        mockMvc.perform(put("/api/category/update/{id}", categoryId).session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(payload)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.name").value("测试分类A-改"))
                .andExpect(jsonPath("$.data.status").value(0));
        mockMvc.perform(get("/api/category/list"))
                .andExpect(jsonPath("$.data.length()").value(5));

        Long productId = insertProduct("分类占用测试商品", categoryId, 1);
        String adminListResponse = mockMvc.perform(get("/api/category/admin/list").session(adminSession))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        long productCount = -1;
        for (com.fasterxml.jackson.databind.JsonNode categoryNode : objectMapper.readTree(adminListResponse)
                .path("data")) {
            if (categoryNode.path("id").asLong() == categoryId) {
                productCount = categoryNode.path("productCount").asLong();
            }
        }
        assertThat(productCount).isEqualTo(1);

        mockMvc.perform(delete("/api/category/delete/{id}", categoryId).session(adminSession))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CATEGORY_IN_USE"));

        jdbcTemplate.update("DELETE FROM product WHERE id = ?", productId);
        mockMvc.perform(delete("/api/category/delete/{id}", categoryId).session(adminSession))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/category/admin/list").session(adminSession))
                .andExpect(jsonPath("$.data.length()").value(5));
    }

    @Test
    void productPageSupportsKeywordCategoryStatusAndPagination() throws Exception {
        MockHttpSession adminSession = adminSession("product-page-admin");
        Long first = createProductViaApi(adminSession, "分页测试机 一号", 1, 1);
        Long second = createProductViaApi(adminSession, "分页测试机 二号", 1, 1);
        Long hidden = createProductViaApi(adminSession, "分页测试机 下架", 1, 0);
        assertThat(first).isPositive();
        assertThat(second).isPositive();
        assertThat(hidden).isPositive();

        mockMvc.perform(get("/api/product/page")
                        .param("keyword", "分页测试机")
                        .param("categoryId", "1")
                        .param("page", "1")
                        .param("size", "2"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(2))
                .andExpect(jsonPath("$.data.items.length()").value(2))
                .andExpect(jsonPath("$.data.totalPages").value(1));

        mockMvc.perform(get("/api/product/page")
                        .param("keyword", "分页测试机")
                        .param("page", "2")
                        .param("size", "2"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(2))
                .andExpect(jsonPath("$.data.items.length()").value(0));

        mockMvc.perform(get("/api/product/admin/page").session(adminSession)
                        .param("keyword", "分页测试机")
                        .param("status", "0"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(1))
                .andExpect(jsonPath("$.data.items[0].id").value(hidden.intValue()));

        MockHttpSession userSession = sessionFor(createUser("product-page-buyer"));
        mockMvc.perform(get("/api/product/admin/page").session(userSession))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/product/page").param("size", "0"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_ARGUMENT"));
    }

    @Test
    void productCreateValidatesCategoryAndExposesCreatedId() throws Exception {
        MockHttpSession adminSession = adminSession("product-validation-admin");
        Map<String, Object> payload = new HashMap<>();
        payload.put("name", "无分类商品");
        payload.put("description", "test");
        payload.put("price", 1);
        payload.put("stock", 1);
        payload.put("categoryId", 9999);
        mockMvc.perform(post("/api/product/add").session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(payload)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_ARGUMENT"));

        payload.put("categoryId", 1);
        mockMvc.perform(post("/api/product/add").session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(payload)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.id").isNumber())
                .andExpect(jsonPath("$.data.status").value(1));
    }

    private Long createProductViaApi(MockHttpSession session, String name, int categoryId, int status)
            throws Exception {
        Map<String, Object> payload = new HashMap<>();
        payload.put("name", name);
        payload.put("description", "分页与搜索测试商品");
        payload.put("price", 100);
        payload.put("stock", 10);
        payload.put("categoryId", categoryId);
        payload.put("status", status);
        String response = mockMvc.perform(post("/api/product/add").session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(payload)))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(response).path("data").path("id").asLong();
    }

    private Long insertProduct(String name, long categoryId, int status) {
        return jdbcTemplate.queryForObject("INSERT INTO product (name, description, price, stock, image,"
                        + " category_id, status, has_sku, create_time, update_time)"
                        + " VALUES (?, 'test', 10.00, 1, NULL, ?, ?, FALSE, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)"
                        + " RETURNING id",
                Long.class, name, categoryId, status);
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

    private MockHttpSession adminSession(String username) {
        User user = createUser(username);
        user.setRole(1);
        userMapper.update(user);
        User stored = userMapper.findByUsername(username);
        stored.setPassword(null);
        return sessionFor(stored);
    }

    private MockHttpSession sessionFor(User user) {
        MockHttpSession session = new MockHttpSession();
        session.setAttribute(CurrentUser.SESSION_KEY, user);
        return session;
    }
}
