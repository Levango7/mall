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
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;

import java.util.HashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** 账号资料与修改密码：只能操作当前登录用户，且不得借资料更新改用户名、角色或密码 */
@SpringBootTest
@AutoConfigureMockMvc
class UserProfileIntegrationTest {
    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private JdbcTemplate jdbcTemplate;
    @Autowired private UserService userService;
    @Autowired private UserMapper userMapper;
    @Autowired private PasswordEncoder passwordEncoder;

    @BeforeEach
    void cleanUp() {
        jdbcTemplate.execute("TRUNCATE TABLE user_address, \"user\" RESTART IDENTITY CASCADE");
    }

    @Test
    void profileAndPasswordRequireLogin() throws Exception {
        mockMvc.perform(put("/api/user/profile")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(profilePayload())))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(put("/api/user/password")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                passwordPayload("Secret123", "NewSecret123"))))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void profileUpdatesOnlyContactFieldsAndPreservesIdentityAndCredentials() throws Exception {
        User user = createUser("profile-owner");
        String originalPassword = user.getPassword();
        MockHttpSession session = sessionFor(user);

        Map<String, Object> payload = new HashMap<>(profilePayload());
        payload.put("username", "hacked-name");
        payload.put("role", 1);
        mockMvc.perform(put("/api/user/profile").session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(payload)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.username").value("profile-owner"))
                .andExpect(jsonPath("$.data.role").value(0))
                .andExpect(jsonPath("$.data.email").value("new-email@example.com"))
                .andExpect(jsonPath("$.data.phone").value("13900000000"))
                .andExpect(jsonPath("$.data.address").value("上海市新地址 100 号"));

        User stored = userMapper.findById(user.getId());
        assertThat(stored.getUsername()).isEqualTo("profile-owner");
        assertThat(stored.getRole()).isZero();
        assertThat(stored.getPassword()).isEqualTo(originalPassword);
        assertThat(stored.getEmail()).isEqualTo("new-email@example.com");
        User sessionUser = (User) session.getAttribute(CurrentUser.SESSION_KEY);
        assertThat(sessionUser.getEmail()).isEqualTo("new-email@example.com");
        assertThat(sessionUser.getPassword()).isNull();
    }

    @Test
    void profileValidatesEmailPhoneAndAddress() throws Exception {
        MockHttpSession session = sessionFor(createUser("profile-validation"));

        Map<String, Object> invalidEmail = profilePayload();
        invalidEmail.put("email", "not-an-email");
        mockMvc.perform(put("/api/user/profile").session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(invalidEmail)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));

        Map<String, Object> invalidPhone = profilePayload();
        invalidPhone.put("phone", "abc");
        mockMvc.perform(put("/api/user/profile").session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(invalidPhone)))
                .andExpect(status().isBadRequest());

        Map<String, Object> blankAddress = profilePayload();
        blankAddress.put("address", "   ");
        mockMvc.perform(put("/api/user/profile").session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(blankAddress)))
                .andExpect(status().isBadRequest());
    }

    @Test
    void passwordChangeRejectsWrongCurrentPasswordAndSamePassword() throws Exception {
        User user = createUser("password-validation");
        String originalPassword = user.getPassword();
        MockHttpSession session = sessionFor(user);

        mockMvc.perform(put("/api/user/password").session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                passwordPayload("WrongPassword", "NewSecret123"))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("当前密码不正确"));

        mockMvc.perform(put("/api/user/password").session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                passwordPayload("Secret123", "Secret123"))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("新密码不能与当前密码相同"));

        assertThat(userMapper.findById(user.getId()).getPassword()).isEqualTo(originalPassword);
        assertThat(session.isInvalid()).isFalse();
    }

    @Test
    void passwordChangeUpdatesHashAndInvalidatesSession() throws Exception {
        User user = createUser("password-success");
        MockHttpSession session = sessionFor(user);

        mockMvc.perform(put("/api/user/password").session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                passwordPayload("Secret123", "NewSecret123"))))
                .andExpect(status().isOk());

        User stored = userMapper.findById(user.getId());
        assertThat(passwordEncoder.matches("NewSecret123", stored.getPassword())).isTrue();
        assertThat(passwordEncoder.matches("Secret123", stored.getPassword())).isFalse();
        assertThat(userService.login("password-success", "Secret123")).isNull();
        assertThat(userService.login("password-success", "NewSecret123")).isNotNull();
        assertThat(session.isInvalid()).isTrue();
    }

    private Map<String, Object> profilePayload() {
        Map<String, Object> payload = new HashMap<>();
        payload.put("email", "new-email@example.com");
        payload.put("phone", "13900000000");
        payload.put("address", "  上海市新地址 100 号  ");
        return payload;
    }

    private Map<String, Object> passwordPayload(String currentPassword, String newPassword) {
        Map<String, Object> payload = new HashMap<>();
        payload.put("currentPassword", currentPassword);
        payload.put("newPassword", newPassword);
        return payload;
    }

    private User createUser(String username) {
        User user = new User();
        user.setUsername(username);
        user.setPassword("Secret123");
        user.setEmail(username + "@example.com");
        user.setPhone("13800000000");
        user.setAddress("原始联系地址");
        userService.register(user);
        return userMapper.findByUsername(username);
    }

    private MockHttpSession sessionFor(User user) {
        User sessionUser = userMapper.findById(user.getId());
        sessionUser.setPassword(null);
        MockHttpSession session = new MockHttpSession();
        session.setAttribute(CurrentUser.SESSION_KEY, sessionUser);
        return session;
    }
}
