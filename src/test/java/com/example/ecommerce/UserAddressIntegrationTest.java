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

/** P1：用户地址簿 CRUD、默认地址与归属校验 */
@SpringBootTest
@AutoConfigureMockMvc
class UserAddressIntegrationTest {
    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private JdbcTemplate jdbcTemplate;
    @Autowired private UserService userService;
    @Autowired private UserMapper userMapper;

    @BeforeEach
    void cleanUp() {
        jdbcTemplate.execute("TRUNCATE TABLE user_address, \"user\" RESTART IDENTITY CASCADE");
    }

    @Test
    void addressBookSupportsCreateDefaultUpdateAndDelete() throws Exception {
        User user = createUser("address-owner");
        MockHttpSession session = sessionFor(user);

        long firstId = createAddress(session, "张三", "13800000001", "上海市浦东新区世纪大道 1 号", true);
        long secondId = createAddress(session, "李四", "13800000002", "北京市海淀区中关村大街 2 号", false);

        mockMvc.perform(get("/api/user/address/list").session(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(2))
                .andExpect(jsonPath("$.data[0].id").value((int) firstId))
                .andExpect(jsonPath("$.data[0].isDefault").value(true))
                .andExpect(jsonPath("$.data[1].isDefault").value(false));

        mockMvc.perform(post("/api/user/address/default/{id}", secondId).session(session))
                .andExpect(status().isOk());
        assertThat(defaultAddressId(user.getId())).isEqualTo(secondId);

        Map<String, Object> update = addressPayload("李四-改", "13800000003",
                "北京市朝阳区建国路 3 号", true);
        mockMvc.perform(put("/api/user/address/update/{id}", secondId).session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(update)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.recipientName").value("李四-改"))
                .andExpect(jsonPath("$.data.isDefault").value(true));
        assertThat(defaultAddressId(user.getId())).isEqualTo(secondId);

        // 删除默认地址后，剩余地址自动补位为默认
        mockMvc.perform(delete("/api/user/address/delete/{id}", secondId).session(session))
                .andExpect(status().isOk());
        assertThat(defaultAddressId(user.getId())).isEqualTo(firstId);
        mockMvc.perform(get("/api/user/address/list").session(session))
                .andExpect(jsonPath("$.data.length()").value(1));
    }

    @Test
    void addressBelongsToItsOwnerAndInputIsValidated() throws Exception {
        User owner = createUser("address-owner-2");
        User other = createUser("address-other");
        MockHttpSession ownerSession = sessionFor(owner);
        MockHttpSession otherSession = sessionFor(other);
        long addressId = createAddress(ownerSession, "王五", "13800000004", "广州市天河区体育西路 4 号", true);

        Map<String, Object> update = addressPayload("越权修改", "13800000005", "深圳市南山区 5 号", false);
        mockMvc.perform(put("/api/user/address/update/{id}", addressId).session(otherSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(update)))
                .andExpect(status().isNotFound());
        mockMvc.perform(delete("/api/user/address/delete/{id}", addressId).session(otherSession))
                .andExpect(status().isNotFound());
        mockMvc.perform(post("/api/user/address/default/{id}", addressId).session(otherSession))
                .andExpect(status().isNotFound());

        mockMvc.perform(post("/api/user/address/add").session(ownerSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                addressPayload("错误手机号", "abc", "测试地址", false))))
                .andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/user/address/list"))
                .andExpect(status().isUnauthorized());
    }

    private long createAddress(MockHttpSession session, String name, String phone, String address,
                               boolean isDefault) throws Exception {
        String response = mockMvc.perform(post("/api/user/address/add").session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                addressPayload(name, phone, address, isDefault))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.id").isNumber())
                .andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(response).path("data").path("id").asLong();
    }

    private Map<String, Object> addressPayload(String name, String phone, String address,
                                               boolean isDefault) {
        Map<String, Object> payload = new HashMap<>();
        payload.put("recipientName", name);
        payload.put("phone", phone);
        payload.put("address", address);
        payload.put("isDefault", isDefault);
        return payload;
    }

    private Long defaultAddressId(Long userId) {
        return jdbcTemplate.queryForObject(
                "SELECT id FROM user_address WHERE user_id = ? AND is_default = TRUE AND status = 1",
                Long.class, userId);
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
