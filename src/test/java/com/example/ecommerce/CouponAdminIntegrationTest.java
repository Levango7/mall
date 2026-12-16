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
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** 管理端优惠券运营接口与领券中心闭环 */
@SpringBootTest
@AutoConfigureMockMvc
class CouponAdminIntegrationTest {
    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private JdbcTemplate jdbcTemplate;
    @Autowired private UserService userService;
    @Autowired private UserMapper userMapper;

    @BeforeEach
    void setUp() {
        jdbcTemplate.execute("TRUNCATE TABLE coupon_event_log, user_coupon, coupon_scope, coupon_template"
                + " RESTART IDENTITY CASCADE");
    }

    @Test
    void adminCreatesTemplateThenUserSeesAndClaimsIt() throws Exception {
        User admin = createAdmin("coupon-admin-create");
        MockHttpSession adminSession = sessionFor(admin);

        JsonNode created = createTemplate(adminSession, templatePayload("新客满减券", 100, 10, 10, 1));
        long templateId = created.path("id").asLong();

        mockMvc.perform(get("/api/admin/coupon/templates").session(adminSession))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(1))
                .andExpect(jsonPath("$.data[0].id").value(templateId))
                .andExpect(jsonPath("$.data[0].status").value(1));

        User buyer = createUser("coupon-buyer-claim");
        MockHttpSession buyerSession = sessionFor(buyer);
        mockMvc.perform(get("/api/coupon/available").session(buyerSession))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(1))
                .andExpect(jsonPath("$.data[0].id").value(templateId))
                .andExpect(jsonPath("$.data[0].canClaim").value(true))
                .andExpect(jsonPath("$.data[0].remainingQuantity").value(10))
                .andExpect(jsonPath("$.data[0].claimedByUser").value(0));

        mockMvc.perform(post("/api/coupon/claim").session(buyerSession)
                        .param("templateId", String.valueOf(templateId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.templateId").value(templateId));

        mockMvc.perform(get("/api/coupon/available").session(buyerSession))
                .andExpect(jsonPath("$.data[0].claimedByUser").value(1))
                .andExpect(jsonPath("$.data[0].canClaim").value(false))
                .andExpect(jsonPath("$.data[0].claimBlockedReason").value("已达领取上限"));
    }

    @Test
    void nonAdminCannotManageTemplatesAndInvalidRequestsAreRejected() throws Exception {
        User buyer = createUser("coupon-buyer-forbidden");
        MockHttpSession buyerSession = sessionFor(buyer);
        mockMvc.perform(post("/api/admin/coupon/templates").session(buyerSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(templatePayload("越权券", 0, 5, 10, 1))))
                .andExpect(status().isForbidden());

        User admin = createAdmin("coupon-admin-invalid");
        MockHttpSession adminSession = sessionFor(admin);
        Map<String, Object> missingDiscount = templatePayload("缺少优惠金额", 100, null, 10, 1);
        missingDiscount.remove("discountAmount");
        mockMvc.perform(post("/api/admin/coupon/templates").session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(missingDiscount)))
                .andExpect(status().isBadRequest());

        Map<String, Object> missingTargets = templatePayload("未选商品券", 100, 10, 10, 1);
        missingTargets.put("scopeType", 2);
        mockMvc.perform(post("/api/admin/coupon/templates").session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(missingTargets)))
                .andExpect(status().isBadRequest());

        Map<String, Object> unknownTarget = templatePayload("失效商品券", 100, 10, 10, 1);
        unknownTarget.put("scopeType", 2);
        unknownTarget.put("targetIds", java.util.Collections.singletonList(99999999L));
        mockMvc.perform(post("/api/admin/coupon/templates").session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(unknownTarget)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("不存在或已删除")));

        JsonNode created = createTemplate(adminSession, templatePayload("状态校验券", 0, 5, 10, 1));
        mockMvc.perform(put("/api/admin/coupon/templates/{id}/status", created.path("id").asLong())
                        .session(adminSession).param("status", "9"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void adminCreatesProductAndCategoryScopedTemplatesWithNamedTargets() throws Exception {
        User admin = createAdmin("coupon-admin-scope");
        MockHttpSession adminSession = sessionFor(admin);
        Long productId = jdbcTemplate.queryForObject("SELECT id FROM product ORDER BY id LIMIT 1", Long.class);
        Integer categoryId = jdbcTemplate.queryForObject(
                "SELECT category_id FROM product WHERE id = ?", Integer.class, productId);
        String productName = jdbcTemplate.queryForObject(
                "SELECT name FROM product WHERE id = ?", String.class, productId);
        String categoryName = jdbcTemplate.queryForObject(
                "SELECT name FROM category WHERE id = ?", String.class, categoryId);

        Map<String, Object> productPayload = templatePayload("指定商品券", 0, 8, 10, 1);
        productPayload.put("scopeType", 2);
        // 重复 ID 应去重，避免唯一键冲突
        productPayload.put("targetIds", java.util.Arrays.asList(productId, productId));
        JsonNode productCoupon = createTemplate(adminSession, productPayload);
        long productTemplateId = productCoupon.path("id").asLong();
        org.assertj.core.api.Assertions.assertThat(productCoupon.path("scopeNames").get(0).asText())
                .isEqualTo(productName);
        org.assertj.core.api.Assertions.assertThat(productCoupon.path("missingScopeCount").asInt()).isZero();
        org.assertj.core.api.Assertions.assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM coupon_scope WHERE template_id = ?", Integer.class,
                productTemplateId)).isEqualTo(1);

        Map<String, Object> categoryPayload = templatePayload("指定类目券", 0, 6, 10, 1);
        categoryPayload.put("scopeType", 3);
        categoryPayload.put("targetIds", java.util.Collections.singletonList(categoryId));
        JsonNode categoryCoupon = createTemplate(adminSession, categoryPayload);
        long categoryTemplateId = categoryCoupon.path("id").asLong();
        org.assertj.core.api.Assertions.assertThat(categoryCoupon.path("scopeNames").get(0).asText())
                .isEqualTo(categoryName);

        mockMvc.perform(get("/api/admin/coupon/templates").session(adminSession))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(2))
                .andExpect(jsonPath("$.data[?(@.id == " + productTemplateId + ")].scopeNames[0]")
                        .value(productName))
                .andExpect(jsonPath("$.data[?(@.id == " + categoryTemplateId + ")].scopeNames[0]")
                        .value(categoryName));

        User buyer = createUser("coupon-buyer-scope");
        MockHttpSession buyerSession = sessionFor(buyer);
        mockMvc.perform(get("/api/coupon/available").session(buyerSession))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(2))
                .andExpect(jsonPath("$.data[?(@.id == " + productTemplateId + ")].scopeNames[0]")
                        .value(productName));
    }

    @Test
    void allScopeIgnoresTargetIdsAndReportsMissingHistoricalTargets() throws Exception {
        User admin = createAdmin("coupon-admin-history-scope");
        MockHttpSession adminSession = sessionFor(admin);
        Map<String, Object> allPayload = templatePayload("全场券忽略目标", 0, 5, 10, 1);
        allPayload.put("targetIds", java.util.Arrays.asList(99999999L, null));
        JsonNode allCoupon = createTemplate(adminSession, allPayload);
        long allTemplateId = allCoupon.path("id").asLong();
        org.assertj.core.api.Assertions.assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM coupon_scope WHERE template_id = ?", Integer.class,
                allTemplateId)).isZero();

        Long productId = jdbcTemplate.queryForObject("SELECT id FROM product ORDER BY id LIMIT 1", Long.class);
        Map<String, Object> productPayload = templatePayload("历史商品范围", 0, 5, 10, 1);
        productPayload.put("scopeType", 2);
        productPayload.put("targetIds", java.util.Collections.singletonList(productId));
        long templateId = createTemplate(adminSession, productPayload).path("id").asLong();
        jdbcTemplate.update("INSERT INTO coupon_scope (template_id, scope_type, target_id, create_time)"
                + " VALUES (?, 2, 99999999, CURRENT_TIMESTAMP)", templateId);

        mockMvc.perform(get("/api/admin/coupon/templates").session(adminSession))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[?(@.id == " + templateId + ")].missingScopeCount").value(1));
    }

    @Test
    void adminCanDisableTemplateAndItDisappearsFromCouponCenter() throws Exception {
        User admin = createAdmin("coupon-admin-disable");
        MockHttpSession adminSession = sessionFor(admin);
        long templateId = createTemplate(adminSession, templatePayload("待停用券", 0, 5, 10, 1))
                .path("id").asLong();

        User buyer = createUser("coupon-buyer-disable");
        MockHttpSession buyerSession = sessionFor(buyer);
        mockMvc.perform(get("/api/coupon/available").session(buyerSession))
                .andExpect(jsonPath("$.data.length()").value(1));

        mockMvc.perform(put("/api/admin/coupon/templates/{id}/status", templateId)
                        .session(adminSession).param("status", "2"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value(2));

        mockMvc.perform(get("/api/coupon/available").session(buyerSession))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(0));

        mockMvc.perform(get("/api/admin/coupon/templates").session(adminSession).param("status", "2"))
                .andExpect(jsonPath("$.data.length()").value(1))
                .andExpect(jsonPath("$.data[0].id").value(templateId));
    }

    private JsonNode createTemplate(MockHttpSession session, Map<String, Object> payload) throws Exception {
        String response = mockMvc.perform(post("/api/admin/coupon/templates").session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(payload)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.id").isNumber())
                .andReturn().getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8);
        return objectMapper.readTree(response).path("data");
    }

    private Map<String, Object> templatePayload(String name, int threshold, Integer discountAmount,
                                                int totalQuantity, int perUserLimit) {
        Map<String, Object> payload = new HashMap<>();
        payload.put("name", name);
        payload.put("couponType", 1);
        payload.put("thresholdAmount", BigDecimal.valueOf(threshold));
        if (discountAmount != null) {
            payload.put("discountAmount", BigDecimal.valueOf(discountAmount));
        }
        payload.put("scopeType", 1);
        payload.put("totalQuantity", totalQuantity);
        payload.put("perUserLimit", perUserLimit);
        payload.put("receiveStartTime", Instant.now().minusSeconds(3600).toString());
        payload.put("receiveEndTime", Instant.now().plusSeconds(86400).toString());
        payload.put("validityType", 2);
        payload.put("validDays", 30);
        payload.put("status", 1);
        payload.put("description", "集成测试优惠券");
        return payload;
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
