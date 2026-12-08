package com.example.ecommerce;

import com.example.ecommerce.common.CurrentUser;
import com.example.ecommerce.entity.User;
import com.example.ecommerce.mapper.UserMapper;
import com.example.ecommerce.service.UserService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.AfterEach;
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
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** P1：管理端为无 SKU 商品配置规格并生成 SKU */
@SpringBootTest
@AutoConfigureMockMvc
class SkuAdminIntegrationTest {
    private static final long PRODUCT_ID = 2000L;

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private JdbcTemplate jdbcTemplate;
    @Autowired private UserService userService;
    @Autowired private UserMapper userMapper;

    @BeforeEach
    void setUp() {
        cleanUp();
        jdbcTemplate.update("INSERT INTO product (id, name, description, price, stock, image,"
                        + " category_id, status, has_sku, create_time, update_time)"
                        + " VALUES (?, 'SKU 配置测试商品', 'test', 99.00, 0, NULL, 1, 1, FALSE,"
                        + " CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)",
                PRODUCT_ID);
    }

    @AfterEach
    void tearDown() {
        cleanUp();
    }

    private void cleanUp() {
        jdbcTemplate.update("DELETE FROM product_sku WHERE product_id = ?", PRODUCT_ID);
        jdbcTemplate.update("DELETE FROM product_spec WHERE product_id = ?", PRODUCT_ID);
        jdbcTemplate.update("DELETE FROM product WHERE id = ?", PRODUCT_ID);
    }

    @Test
    void adminCanConfigureSpecsAndGenerateSkus() throws Exception {
        MockHttpSession adminSession = adminSession("sku-admin");

        mockMvc.perform(post("/api/product/{id}/skus/config", PRODUCT_ID).session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(configPayload())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value("OK"));

        assertThat(jdbcTemplate.queryForObject(
                "SELECT has_sku FROM product WHERE id = ?", Boolean.class, PRODUCT_ID)).isTrue();
        assertThat(jdbcTemplate.queryForObject(
                "SELECT price FROM product WHERE id = ?", BigDecimal.class, PRODUCT_ID))
                .isEqualByComparingTo("2999.00");
        assertThat(jdbcTemplate.queryForObject(
                "SELECT stock FROM product WHERE id = ?", Integer.class, PRODUCT_ID)).isEqualTo(7);
        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM product_spec WHERE product_id = ?", Integer.class, PRODUCT_ID))
                .isEqualTo(2);
        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM product_sku WHERE product_id = ?", Integer.class, PRODUCT_ID))
                .isEqualTo(2);

        String skuResponse = mockMvc.perform(get("/api/product/{id}/skus", PRODUCT_ID))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.hasSku").value(true))
                .andExpect(jsonPath("$.data.specs.length()").value(2))
                .andExpect(jsonPath("$.data.skus.length()").value(2))
                .andReturn().getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8);
        JsonNode skus = objectMapper.readTree(skuResponse).path("data").path("skus");
        long blackSkuId = 0;
        String blackCode = null;
        for (JsonNode sku : skus) {
            if ("黑色 / 128GB".equals(sku.path("specText").asText())) {
                blackSkuId = sku.path("id").asLong();
                blackCode = sku.path("skuCode").asText();
            }
        }
        assertThat(blackSkuId).isPositive();
        assertThat(blackCode).isEqualTo("P2000-1");

        // 重复配置必须被拒绝，避免破坏已生成的 SKU 与历史订单
        mockMvc.perform(post("/api/product/{id}/skus/config", PRODUCT_ID).session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(configPayload())))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("SKU_ALREADY_CONFIGURED"));

        Map<String, Object> update = new HashMap<>();
        update.put("price", 2599.00);
        update.put("stock", 8);
        update.put("status", 0);
        mockMvc.perform(put("/api/product/{id}/skus/{skuId}", PRODUCT_ID, blackSkuId)
                        .session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(update)))
                .andExpect(status().isOk());

        assertThat(jdbcTemplate.queryForObject(
                "SELECT price FROM product_sku WHERE id = ?", BigDecimal.class, blackSkuId))
                .isEqualByComparingTo("2599.00");
        assertThat(jdbcTemplate.queryForObject(
                "SELECT status FROM product_sku WHERE id = ?", Integer.class, blackSkuId)).isZero();
        // 汇总展示价取最低 SKU 价，汇总库存为全部 SKU 库存之和
        assertThat(jdbcTemplate.queryForObject(
                "SELECT price FROM product WHERE id = ?", BigDecimal.class, PRODUCT_ID))
                .isEqualByComparingTo("2599.00");
        assertThat(jdbcTemplate.queryForObject(
                "SELECT stock FROM product WHERE id = ?", Integer.class, PRODUCT_ID)).isEqualTo(10);
    }

    @Test
    void skuProductDeleteDowngradesAndProductFormCannotOverridePriceStock() throws Exception {
        MockHttpSession adminSession = adminSession("sku-admin-delete");
        mockMvc.perform(post("/api/product/{id}/skus/config", PRODUCT_ID).session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(configPayload())))
                .andExpect(status().isOk());

        Map<String, Object> update = new HashMap<>();
        update.put("id", PRODUCT_ID);
        update.put("name", "SKU 配置测试商品-改");
        update.put("description", "updated");
        update.put("categoryId", 1);
        update.put("price", 1.00);
        update.put("stock", 1);
        update.put("status", 1);
        mockMvc.perform(put("/api/product/update").session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(update)))
                .andExpect(status().isOk());
        // 有 SKU 的商品不允许通过商品表单覆盖价格与库存
        assertThat(jdbcTemplate.queryForObject(
                "SELECT price FROM product WHERE id = ?", BigDecimal.class, PRODUCT_ID))
                .isEqualByComparingTo("2999.00");
        assertThat(jdbcTemplate.queryForObject(
                "SELECT stock FROM product WHERE id = ?", Integer.class, PRODUCT_ID)).isEqualTo(7);
        assertThat(jdbcTemplate.queryForObject(
                "SELECT name FROM product WHERE id = ?", String.class, PRODUCT_ID))
                .isEqualTo("SKU 配置测试商品-改");

        mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                        .delete("/api/product/delete/{id}", PRODUCT_ID).session(adminSession))
                .andExpect(status().isOk());
        assertThat(jdbcTemplate.queryForObject(
                "SELECT status FROM product WHERE id = ?", Integer.class, PRODUCT_ID)).isZero();
        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM product_sku WHERE product_id = ?", Integer.class, PRODUCT_ID))
                .isEqualTo(2);
    }

    @Test
    void skuConfigurationRequiresAdminAndCompleteCombinations() throws Exception {
        MockHttpSession userSession = sessionFor(createUser("sku-buyer"));
        mockMvc.perform(post("/api/product/{id}/skus/config", PRODUCT_ID).session(userSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(configPayload())))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/api/product/{id}/skus/config", PRODUCT_ID)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(configPayload())))
                .andExpect(status().isUnauthorized());

        MockHttpSession adminSession = adminSession("sku-admin-invalid");
        Map<String, Object> invalid = configPayload();
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> skus = (List<Map<String, Object>>) invalid.get("skus");
        // 只选择颜色，缺少容量规格值
        skus.get(0).put("specValues", new ArrayList<>(Arrays.asList(
                selection("颜色", "黑色"))));
        mockMvc.perform(post("/api/product/{id}/skus/config", PRODUCT_ID).session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(invalid)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_ARGUMENT"));
        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM product_sku WHERE product_id = ?", Integer.class, PRODUCT_ID))
                .isZero();
        assertThat(jdbcTemplate.queryForObject(
                "SELECT has_sku FROM product WHERE id = ?", Boolean.class, PRODUCT_ID)).isFalse();
    }

    private Map<String, Object> configPayload() {
        Map<String, Object> payload = new LinkedHashMap<>();
        List<Map<String, Object>> specs = new ArrayList<>();

        Map<String, Object> color = new LinkedHashMap<>();
        color.put("name", "颜色");
        color.put("values", Arrays.asList(value("黑色"), value("白色")));
        specs.add(color);

        Map<String, Object> storage = new LinkedHashMap<>();
        storage.put("name", "容量");
        storage.put("values", Arrays.asList(value("128GB"), value("256GB")));
        specs.add(storage);
        payload.put("specs", specs);

        List<Map<String, Object>> skus = new ArrayList<>();
        skus.add(sku(null, 2999.00, 5, 1,
                selection("颜色", "黑色"), selection("容量", "128GB")));
        skus.add(sku("TEST-WHITE-256", 3999.00, 2, 1,
                selection("颜色", "白色"), selection("容量", "256GB")));
        payload.put("skus", skus);
        return payload;
    }

    private Map<String, Object> value(String value) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("value", value);
        return map;
    }

    private Map<String, Object> selection(String specName, String value) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("specName", specName);
        map.put("value", value);
        return map;
    }

    private Map<String, Object> sku(String code, double price, int stock, int status,
                                    Map<String, Object>... selections) {
        Map<String, Object> map = new LinkedHashMap<>();
        if (code != null) {
            map.put("skuCode", code);
        }
        map.put("price", price);
        map.put("stock", stock);
        map.put("status", status);
        map.put("specValues", Arrays.asList(selections));
        return map;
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
