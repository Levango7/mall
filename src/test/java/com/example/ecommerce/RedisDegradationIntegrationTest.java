package com.example.ecommerce;

import com.example.ecommerce.security.LoginAttemptService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Redis 不可用时的降级验证：应用可正常启动，商品读取回源 PostgreSQL，登录限流回退本地内存计数，
 * 且不会因为每次请求等待连接超时而阻塞（熔断后跳过 Redis）。
 */
@SpringBootTest(properties = {
        "app.redis.enabled=true",
        "management.health.redis.enabled=false",
        "spring.data.redis.port=16399",
        "spring.data.redis.timeout=200ms",
        "spring.data.redis.connect-timeout=200ms",
        "app.redis.circuit-open-millis=60000",
        "app.security.login-max-failures=2",
        "app.security.login-window-minutes=10"
})
@AutoConfigureMockMvc
class RedisDegradationIntegrationTest {
    @Autowired private MockMvc mockMvc;
    @Autowired private JdbcTemplate jdbcTemplate;
    @Autowired private LoginAttemptService loginAttemptService;

    private String originalProductName;

    @BeforeEach
    void setUp() {
        originalProductName = jdbcTemplate.queryForObject("SELECT name FROM product WHERE id = 1", String.class);
    }

    @AfterEach
    void tearDown() {
        jdbcTemplate.update("UPDATE product SET name = ? WHERE id = 1", originalProductName);
    }

    @Test
    void productReadFallsBackToDatabaseAndReturnsFreshData() throws Exception {
        jdbcTemplate.update("UPDATE product SET name = '降级读取验证' WHERE id = 1");
        mockMvc.perform(get("/api/product/detail/1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.name").value("降级读取验证"));
        mockMvc.perform(get("/api/category/list"))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/product/1/skus"))
                .andExpect(status().isOk());
    }

    @Test
    void loginLimiterFallsBackToLocalCounter() {
        String username = "redis-down-fallback";
        String clientIp = "10.0.0.8";
        loginAttemptService.recordSuccess(username, clientIp);
        assertThat(loginAttemptService.tryAcquire(username, clientIp)).isTrue();
        assertThat(loginAttemptService.tryAcquire(username, clientIp)).isTrue();
        assertThat(loginAttemptService.tryAcquire(username, clientIp)).isFalse();
        loginAttemptService.recordSuccess(username, clientIp);
        assertThat(loginAttemptService.tryAcquire(username, clientIp)).isTrue();
        loginAttemptService.recordSuccess(username, clientIp);
    }
}
