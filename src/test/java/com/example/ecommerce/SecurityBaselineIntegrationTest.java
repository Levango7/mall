package com.example.ecommerce;

import com.example.ecommerce.common.CurrentUser;
import com.example.ecommerce.entity.User;
import com.example.ecommerce.mapper.UserMapper;
import com.example.ecommerce.security.CsrfTokenRepository;
import com.example.ecommerce.service.UserService;
import tools.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.util.HashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {
        "app.security.csrf-enabled=true",
        "app.security.login-max-failures=4",
        "app.security.login-window-minutes=10"
})
@AutoConfigureMockMvc
class SecurityBaselineIntegrationTest {
    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private JdbcTemplate jdbcTemplate;
    @Autowired private UserService userService;
    @Autowired private UserMapper userMapper;
    @Autowired private CsrfTokenRepository tokenRepository;
    @Autowired private com.example.ecommerce.security.LoginAttemptService loginAttemptService;

    @BeforeEach
    void cleanDatabase() {
        jdbcTemplate.execute("TRUNCATE TABLE refund, payment_notify_log, payment, order_item, \"order\", cart, \"user\""
                + " RESTART IDENTITY CASCADE");
    }

    @Test
    void unsafeRequestsRequireValidCsrfTokenAndLoginRegisterAreCovered() throws Exception {
        mockMvc.perform(post("/api/user/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"nobody\",\"password\":\"Secret123\"}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("CSRF_INVALID"));

        MockHttpSession session = new MockHttpSession();
        String token = fetchCsrf(session);
        String username = "csrf-register";
        mockMvc.perform(post("/api/user/register").session(session)
                        .header(CsrfTokenRepository.HEADER_NAME, token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(registerPayload(username)))
                .andExpect(status().isOk());
        assertThat(userMapper.findByUsername(username)).isNotNull();

        // 错误 Token 不能执行业务
        mockMvc.perform(post("/api/user/logout").session(session)
                        .header(CsrfTokenRepository.HEADER_NAME, "wrong-token"))
                .andExpect(status().isForbidden());
    }

    @Test
    void loginRotatesSessionAndCsrfTokenAndInvalidatesOldSession() throws Exception {
        String username = "csrf-rotation";
        createUser(username);
        MockHttpSession oldSession = new MockHttpSession();
        String oldToken = fetchCsrf(oldSession);

        MvcResult loginResult = mockMvc.perform(post("/api/user/login").session(oldSession)
                        .header(CsrfTokenRepository.HEADER_NAME, oldToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(loginPayload(username, "Secret123")))
                .andExpect(status().isOk())
                .andReturn();

        assertThat(oldSession.isInvalid()).isTrue();
        MockHttpSession newSession = (MockHttpSession) loginResult.getRequest().getSession(false);
        assertThat(newSession).isNotNull();
        assertThat(newSession).isNotSameAs(oldSession);
        String newToken = (String) newSession.getAttribute(CsrfTokenRepository.SESSION_KEY);
        assertThat(newToken).isNotEqualTo(oldToken);

        // 新 Token 可用于退出；旧 Token 随旧 Session 失效
        mockMvc.perform(post("/api/user/logout").session(newSession)
                        .header(CsrfTokenRepository.HEADER_NAME, newToken))
                .andExpect(status().isOk());
    }

    @Test
    void paymentNotifyRemainsAnonymousButStillNeedsValidSignature() throws Exception {
        Map<String, String> forged = new HashMap<>();
        forged.put("out_trade_no", "UNKNOWN");
        forged.put("sign", "invalid");
        mockMvc.perform(post("/api/payment/notify")
                        .param("out_trade_no", "UNKNOWN")
                        .param("sign", "invalid"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void securityHeadersAndNonLeakingErrorsArePresent() throws Exception {
        mockMvc.perform(get("/api/product/list"))
                .andExpect(status().isOk())
                .andExpect(header().string("X-Content-Type-Options", "nosniff"))
                .andExpect(header().string("X-Frame-Options", "DENY"))
                .andExpect(header().string("Referrer-Policy", "strict-origin-when-cross-origin"))
                .andExpect(header().string("Content-Security-Policy",
                        org.hamcrest.Matchers.containsString("object-src 'none'")));

        createUser("error-format-user");
        User user = userMapper.findByUsername("error-format-user");
        MockHttpSession userSession = new MockHttpSession();
        userSession.setAttribute(CurrentUser.SESSION_KEY, user);
        mockMvc.perform(get("/api/order/detail/not-a-number").session(userSession))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("请求参数不合法"))
                .andExpect(result -> {
                    String body = result.getResponse().getContentAsString();
                    assertThat(body).doesNotContain("Exception", "stackTrace", "SQLException");
                });
    }

    @Test
    void missingRoutesAndWrongMethodsReturnJsonErrorsAndAssetsAreCacheable() throws Exception {
        mockMvc.perform(get("/not-exists-page.html"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));

        MockHttpSession session = new MockHttpSession();
        String token = fetchCsrf(session);
        mockMvc.perform(post("/api/product/list").session(session)
                        .header(CsrfTokenRepository.HEADER_NAME, token))
                .andExpect(status().isMethodNotAllowed())
                .andExpect(jsonPath("$.code").value("METHOD_NOT_ALLOWED"));
        mockMvc.perform(post("/api/user/login").session(session)
                        .header(CsrfTokenRepository.HEADER_NAME, token)
                        .contentType(MediaType.TEXT_PLAIN).content("not-json"))
                .andExpect(status().isUnsupportedMediaType())
                .andExpect(jsonPath("$.code").value("UNSUPPORTED_MEDIA_TYPE"));

        mockMvc.perform(get("/vendor/bootstrap.min.css"))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "public, max-age=604800"));
        mockMvc.perform(get("/common.css"))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "public, max-age=3600"));
        mockMvc.perform(get("/index.html"))
                .andExpect(status().isOk())
                .andExpect(header().doesNotExist("Cache-Control"));
    }

    @Test
    void repeatedLoginFailuresAreLockedAndSuccessClearsCounter() throws Exception {
        String lockedUser = "login-locked";
        createUser(lockedUser);
        for (int i = 0; i < 4; i++) {
            attemptLogin(lockedUser, "wrong-password", 401);
        }
        attemptLogin(lockedUser, "Secret123", 429);

        String resetUser = "login-reset";
        createUser(resetUser);
        for (int i = 0; i < 3; i++) {
            attemptLogin(resetUser, "wrong-password", 401);
        }
        attemptLogin(resetUser, "Secret123", 200);
        for (int i = 0; i < 3; i++) {
            attemptLogin(resetUser, "wrong-password", 401);
        }
        // 若成功未清零，此前累计已超过阈值；清零后应仍可成功登录
        attemptLogin(resetUser, "Secret123", 200);
    }

    @Test
    void concurrentLoginAttemptsCannotBypassAtomicThreshold() throws Exception {
        String username = "login-atomic";
        int threads = 10;
        java.util.concurrent.ExecutorService executor = java.util.concurrent.Executors.newFixedThreadPool(threads);
        java.util.concurrent.CountDownLatch start = new java.util.concurrent.CountDownLatch(1);
        java.util.concurrent.CountDownLatch done = new java.util.concurrent.CountDownLatch(threads);
        java.util.List<Boolean> allowed = java.util.Collections.synchronizedList(new java.util.ArrayList<>());
        for (int i = 0; i < threads; i++) {
            executor.submit(() -> {
                try {
                    start.await();
                    allowed.add(loginAttemptService.tryAcquire(username, "127.0.0.1"));
                } catch (InterruptedException ex) {
                    Thread.currentThread().interrupt();
                } finally {
                    done.countDown();
                }
            });
        }
        start.countDown();
        assertThat(done.await(10, java.util.concurrent.TimeUnit.SECONDS)).isTrue();
        executor.shutdownNow();

        assertThat(allowed).hasSize(threads);
        assertThat(allowed.stream().filter(Boolean::booleanValue).count()).isEqualTo(4);
        assertThat(loginAttemptService.tryAcquire(username, "127.0.0.1")).isFalse();
        loginAttemptService.recordSuccess(username, "127.0.0.1");
        assertThat(loginAttemptService.tryAcquire(username, "127.0.0.1")).isTrue();
    }

    private void attemptLogin(String username, String password, int expectedStatus) throws Exception {
        MockHttpSession session = new MockHttpSession();
        String token = fetchCsrf(session);
        mockMvc.perform(post("/api/user/login").session(session)
                        .header(CsrfTokenRepository.HEADER_NAME, token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(loginPayload(username, password)))
                .andExpect(status().is(expectedStatus));
    }

    private String fetchCsrf(MockHttpSession session) throws Exception {
        MvcResult result = mockMvc.perform(get("/api/user/csrf-token").session(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.token").isString())
                .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString())
                .path("data").path("token").asText();
    }

    private void createUser(String username) {
        User user = new User();
        user.setUsername(username);
        user.setPassword("Secret123");
        user.setEmail(username + "@example.com");
        user.setPhone("13800000000");
        user.setAddress("Security Test");
        userService.register(user);
    }

    private String registerPayload(String username) {
        return "{\"username\":\"" + username + "\",\"password\":\"Secret123\","
                + "\"email\":\"" + username + "@example.com\",\"phone\":\"13800000000\","
                + "\"address\":\"Security Test\"}";
    }

    private String loginPayload(String username, String password) {
        return "{\"username\":\"" + username + "\",\"password\":\"" + password + "\"}";
    }
}
