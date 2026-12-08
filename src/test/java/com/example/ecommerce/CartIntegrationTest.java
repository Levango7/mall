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

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class CartIntegrationTest {
    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private JdbcTemplate jdbcTemplate;
    @Autowired private UserService userService;
    @Autowired private UserMapper userMapper;

    @BeforeEach
    void setUp() {
        jdbcTemplate.execute("TRUNCATE TABLE coupon_event_log, user_coupon, coupon_scope, coupon_template,"
                + " product_sku_spec, product_sku, product_spec_value, product_spec,"
                + " payment_notify_log, payment, refund, order_item, \"order\", cart, \"user\""
                + " RESTART IDENTITY CASCADE");
        jdbcTemplate.update("DELETE FROM product WHERE id > 8");
        jdbcTemplate.update("UPDATE product SET stock = 100, status = 1, has_sku = FALSE WHERE id = 1");
        jdbcTemplate.update("UPDATE product SET stock = 200, status = 1, has_sku = FALSE WHERE id = 3");
    }

    @Test
    void cartCrudAndCount() throws Exception {
        mockMvc.perform(get("/api/cart/list")).andExpect(status().isUnauthorized());

        User user = createUser("cart-crud-user");
        MockHttpSession session = sessionFor(user);
        addCart(session, 1, 2);
        addCart(session, 3, 1);

        mockMvc.perform(get("/api/cart/list").session(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(2))
                .andExpect(jsonPath("$.data[0].productId").value(3))
                .andExpect(jsonPath("$.data[0].quantity").value(1))
                .andExpect(jsonPath("$.data[0].available").value(true));
        mockMvc.perform(get("/api/cart/count").session(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data").value(3));

        Long productOneCart = cartId(user.getId(), 1);
        mockMvc.perform(put("/api/cart/update/quantity").session(session)
                        .param("cartId", String.valueOf(productOneCart)).param("quantity", "5"))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/cart/count").session(session))
                .andExpect(jsonPath("$.data").value(6));

        mockMvc.perform(delete("/api/cart/delete/{id}", cartId(user.getId(), 3)).session(session))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/cart/count").session(session))
                .andExpect(jsonPath("$.data").value(5));

        mockMvc.perform(delete("/api/cart/clear").session(session))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/cart/count").session(session))
                .andExpect(jsonPath("$.data").value(0));
        mockMvc.perform(get("/api/cart/list").session(session))
                .andExpect(jsonPath("$.data.length()").value(0));
    }

    @Test
    void cartLimitsAndAuthorization() throws Exception {
        User owner = createUser("cart-owner");
        User other = createUser("cart-other");
        MockHttpSession ownerSession = sessionFor(owner);
        MockHttpSession otherSession = sessionFor(other);
        addCart(ownerSession, 1, 60);

        mockMvc.perform(post("/api/cart/add").session(ownerSession)
                        .param("productId", "1").param("quantity", "50"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CART_QUANTITY_LIMIT"));
        mockMvc.perform(post("/api/cart/add").session(ownerSession)
                        .param("productId", "1").param("quantity", "101"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_ARGUMENT"));

        Long ownerCartId = cartId(owner.getId(), 1);
        mockMvc.perform(put("/api/cart/update/quantity").session(otherSession)
                        .param("cartId", String.valueOf(ownerCartId)).param("quantity", "1"))
                .andExpect(status().isNotFound());
        mockMvc.perform(delete("/api/cart/delete/{id}", ownerCartId).session(otherSession))
                .andExpect(status().isNotFound());
        mockMvc.perform(get("/api/cart/count")).andExpect(status().isUnauthorized());
    }

    @Test
    void invalidCleanupAndBatchDelete() throws Exception {
        User user = createUser("cart-clean-user");
        MockHttpSession session = sessionFor(user);
        addCart(session, 1, 1);
        addCart(session, 3, 1);
        jdbcTemplate.update("UPDATE product SET status = 0 WHERE id = 3");

        String listJson = mockMvc.perform(get("/api/cart/list").session(session))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8);
        JsonNode invalidItem = findItemByProductId(listJson, 3);
        assertThat(invalidItem.path("available").asBoolean()).isFalse();
        assertThat(invalidItem.path("unavailableReason").asText()).isEqualTo("商品已下架");

        mockMvc.perform(delete("/api/cart/invalid").session(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data").value(1));
        mockMvc.perform(get("/api/cart/list").session(session))
                .andExpect(jsonPath("$.data.length()").value(1));

        jdbcTemplate.update("UPDATE product SET status = 1 WHERE id = 3");
        addCart(session, 3, 2);
        String batchIds = cartId(user.getId(), 1) + "," + cartId(user.getId(), 3);
        mockMvc.perform(delete("/api/cart/batch").session(session).param("cartIds", batchIds))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data").value(2));
        mockMvc.perform(get("/api/cart/list").session(session))
                .andExpect(jsonPath("$.data.length()").value(0));

        // 批量删除不会删除他人购物车项
        addCart(session, 1, 1);
        Long ownerCartId = cartId(user.getId(), 1);
        User other = createUser("cart-clean-other");
        MockHttpSession otherSession = sessionFor(other);
        mockMvc.perform(delete("/api/cart/batch").session(otherSession)
                        .param("cartIds", String.valueOf(ownerCartId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data").value(0));
        mockMvc.perform(get("/api/cart/list").session(session))
                .andExpect(jsonPath("$.data.length()").value(1));
    }

    @Test
    void checkoutValidatesOwnershipAndAvailability() throws Exception {
        User owner = createUser("cart-checkout-owner");
        User other = createUser("cart-checkout-other");
        MockHttpSession ownerSession = sessionFor(owner);
        MockHttpSession otherSession = sessionFor(other);
        addCart(ownerSession, 1, 2);
        Long cartId = cartId(owner.getId(), 1);

        mockMvc.perform(get("/api/cart/checkout").session(ownerSession)
                        .param("cartIds", String.valueOf(cartId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items.length()").value(1))
                .andExpect(jsonPath("$.data.totalAmount").value(15998.00))
                .andExpect(jsonPath("$.data.allAvailable").value(true));

        mockMvc.perform(get("/api/cart/checkout").session(otherSession)
                        .param("cartIds", String.valueOf(cartId)))
                .andExpect(status().isNotFound());
        mockMvc.perform(get("/api/cart/checkout").session(ownerSession))
                .andExpect(status().isBadRequest());

        jdbcTemplate.update("UPDATE product SET status = 0 WHERE id = 1");
        mockMvc.perform(get("/api/cart/checkout").session(ownerSession)
                        .param("cartIds", String.valueOf(cartId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.allAvailable").value(false))
                .andExpect(jsonPath("$.data.items[0].available").value(false))
                .andExpect(jsonPath("$.data.items[0].unavailableReason").value("商品已下架"));
    }

    private void addCart(MockHttpSession session, long productId, int quantity) throws Exception {
        mockMvc.perform(post("/api/cart/add").session(session)
                        .param("productId", String.valueOf(productId))
                        .param("quantity", String.valueOf(quantity)))
                .andExpect(status().isOk());
    }

    private Long cartId(Long userId, long productId) {
        return jdbcTemplate.queryForObject("SELECT id FROM cart WHERE user_id = ? AND product_id = ?"
                + " AND sku_id IS NULL", Long.class, userId, productId);
    }

    private JsonNode findItemByProductId(String json, long productId) throws Exception {
        for (JsonNode item : objectMapper.readTree(json).path("data")) {
            if (item.path("productId").asLong() == productId) {
                return item;
            }
        }
        throw new AssertionError("购物车中未找到商品: " + productId);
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
