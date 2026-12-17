package com.example.ecommerce;

import com.example.ecommerce.cache.RedisBloomFilter;
import com.example.ecommerce.cache.RedisCacheTemplate;
import com.example.ecommerce.common.CurrentUser;
import com.example.ecommerce.entity.User;
import com.example.ecommerce.mapper.UserMapper;
import com.example.ecommerce.security.LoginAttemptService;
import com.example.ecommerce.service.UserService;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 真实 Redis 8.12.2 集成验证（缓存/布隆过滤器/互斥重建/登录限流）。
 * 默认不随基线测试运行，需设置环境变量 REDIS_TEST_ENABLED=true 并启动本地 Redis（默认端口 16379）。
 */
@SpringBootTest(properties = {
        "app.redis.enabled=true",
        "management.health.redis.enabled=false",
        "spring.data.redis.port=16379",
        "spring.data.redis.timeout=1s",
        "spring.data.redis.connect-timeout=1s",
        "app.redis.mutex-wait-millis=600",
        "app.security.login-max-failures=4",
        "app.security.login-window-minutes=10"
})
@AutoConfigureMockMvc
@EnabledIfEnvironmentVariable(named = "REDIS_TEST_ENABLED", matches = "true")
class RedisFeatureIntegrationTest {
    private static final String[] CLEAN_PATTERNS = {
            "ecommerce:product:*", "ecommerce:category:*", "ecommerce:login:*",
            "ecommerce:lock:*", "ecommerce:test:*"
    };

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private JdbcTemplate jdbcTemplate;
    @Autowired private StringRedisTemplate redisTemplate;
    @Autowired private RedisCacheTemplate cacheTemplate;
    @Autowired private RedisBloomFilter bloomFilter;
    @Autowired private LoginAttemptService loginAttemptService;
    @Autowired private UserService userService;
    @Autowired private UserMapper userMapper;

    private String originalProductName;

    @BeforeEach
    void setUp() {
        originalProductName = jdbcTemplate.queryForObject("SELECT name FROM product WHERE id = 1", String.class);
        deleteCacheKeys();
        jdbcTemplate.update("DELETE FROM \"user\" WHERE username IN ('cache-admin', 'category-admin', 'redis-login-http')");
        jdbcTemplate.update("DELETE FROM category WHERE name = '缓存测试分类'");
        bloomFilter.addProductId(1L);
    }

    @AfterEach
    void tearDown() {
        jdbcTemplate.update("UPDATE product SET name = ? WHERE id = 1", originalProductName);
        jdbcTemplate.update("DELETE FROM category WHERE name = '缓存测试分类'");
        jdbcTemplate.update("DELETE FROM \"user\" WHERE username IN ('cache-admin', 'category-admin', 'redis-login-http')");
        deleteCacheKeys();
    }

    @Test
    void productDetailCacheUsesJsonAndEvictsAfterAdminUpdate() throws Exception {
        mockMvc.perform(get("/api/product/detail/1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.name").value(originalProductName));

        String key = "ecommerce:product:detail:1";
        String cached = redisTemplate.opsForValue().get(key);
        assertThat(cached).isNotNull();
        assertThat(objectMapper.readTree(cached).path("name").asText()).isEqualTo(originalProductName);
        Long ttl = redisTemplate.getExpire(key, TimeUnit.SECONDS);
        assertThat(ttl).isBetween(1L, 691L);

        // 直接改库后接口仍返回缓存值，证明读路径命中 Redis
        jdbcTemplate.update("UPDATE product SET name = '直接改库验证缓存命中' WHERE id = 1");
        mockMvc.perform(get("/api/product/detail/1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.name").value(originalProductName));

        MockHttpSession adminSession = adminSession("cache-admin");
        Map<String, Object> payload = new HashMap<>();
        payload.put("id", 1);
        payload.put("name", "缓存更新验证商品");
        mockMvc.perform(put("/api/product/update").session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(payload)))
                .andExpect(status().isOk());

        // 事务提交后失效缓存，下一次读取回源并重新回填
        assertThat(redisTemplate.hasKey(key)).isFalse();
        mockMvc.perform(get("/api/product/detail/1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.name").value("缓存更新验证商品"));
        assertThat(redisTemplate.hasKey(key)).isTrue();
    }

    @Test
    void bloomFilterBlocksMissingIdsAndNullCacheCoversFalsePositives() throws Exception {
        assertThat(bloomFilter.isDefinitelyAbsent(999999L)).isTrue();
        mockMvc.perform(get("/api/product/detail/999999"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));
        assertThat(redisTemplate.hasKey("ecommerce:product:detail:999999")).isFalse();
        mockMvc.perform(get("/api/product/999999/skus"))
                .andExpect(status().isNotFound());

        // 仅写入布隆过滤器、数据库不存在的 ID：模拟布隆误判，走空结果短 TTL 缓存
        bloomFilter.addProductId(888888L);
        assertThat(bloomFilter.isDefinitelyAbsent(888888L)).isFalse();
        mockMvc.perform(get("/api/product/detail/888888")).andExpect(status().isNotFound());
        String key = "ecommerce:product:detail:888888";
        assertThat(redisTemplate.opsForValue().get(key)).isEqualTo(RedisCacheTemplate.NULL_SENTINEL);
        Long ttl = redisTemplate.getExpire(key, TimeUnit.SECONDS);
        assertThat(ttl).isBetween(1L, 37L);
    }

    @Test
    void hotKeyRebuildIsSerializedByMutex() throws Exception {
        String key = "test:hot-key";
        TypeReference<Map<String, Object>> type = new TypeReference<>() { };
        AtomicInteger loads = new AtomicInteger();
        int threads = 8;
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<Map<String, Object>>> futures = new ArrayList<>();
        try {
            for (int i = 0; i < threads; i++) {
                futures.add(pool.submit(() -> {
                    start.await();
                    return cacheTemplate.getOrLoad(key, type, 60, () -> {
                        loads.incrementAndGet();
                        try {
                            Thread.sleep(150L);
                        } catch (InterruptedException ex) {
                            Thread.currentThread().interrupt();
                        }
                        return Map.of("value", "ok");
                    }, null);
                }));
            }
            start.countDown();
            for (Future<Map<String, Object>> future : futures) {
                Map<String, Object> result = future.get(10, TimeUnit.SECONDS);
                assertThat(result).containsEntry("value", "ok");
            }
        } finally {
            pool.shutdownNow();
        }
        assertThat(loads.get()).isEqualTo(1);
        assertThat(redisTemplate.hasKey("ecommerce:test:hot-key")).isTrue();
    }

    @Test
    void categoryCacheEvictedAfterCreateAndDelete() throws Exception {
        mockMvc.perform(get("/api/category/list")).andExpect(status().isOk());
        String key = "ecommerce:category:active";
        assertThat(redisTemplate.hasKey(key)).isTrue();
        Long ttl = redisTemplate.getExpire(key, TimeUnit.SECONDS);
        assertThat(ttl).isBetween(1L, 2071L);

        MockHttpSession adminSession = adminSession("category-admin");
        String body = "{\"name\":\"缓存测试分类\",\"sortNo\":99,\"status\":1}";
        String response = mockMvc.perform(post("/api/category/add").session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        long categoryId = objectMapper.readTree(response).path("data").path("id").asLong();

        assertThat(redisTemplate.hasKey(key)).isFalse();
        String listAfterCreate = mockMvc.perform(get("/api/category/list"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        assertThat(listAfterCreate).contains("缓存测试分类");

        mockMvc.perform(delete("/api/category/delete/" + categoryId).session(adminSession))
                .andExpect(status().isOk());
        assertThat(redisTemplate.hasKey(key)).isFalse();
        String listAfterDelete = mockMvc.perform(get("/api/category/list"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        assertThat(listAfterDelete).doesNotContain("缓存测试分类");
    }

    @Test
    void redisLoginLimiterIsAtomicUnderConcurrency() throws Exception {
        String username = "redis-login-limit";
        String clientIp = "10.0.0.7";
        loginAttemptService.recordSuccess(username, clientIp);

        int threads = 10;
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch start = new CountDownLatch(1);
        CountDownLatch done = new CountDownLatch(threads);
        List<Boolean> allowed = Collections.synchronizedList(new ArrayList<>());
        try {
            for (int i = 0; i < threads; i++) {
                pool.submit(() -> {
                    try {
                        start.await();
                        allowed.add(loginAttemptService.tryAcquire(username, clientIp));
                    } catch (InterruptedException ex) {
                        Thread.currentThread().interrupt();
                    } finally {
                        done.countDown();
                    }
                });
            }
            start.countDown();
            assertThat(done.await(10, TimeUnit.SECONDS)).isTrue();
        } finally {
            pool.shutdownNow();
        }
        assertThat(allowed).hasSize(threads);
        assertThat(allowed.stream().filter(Boolean::booleanValue).count()).isEqualTo(4);
        assertThat(loginAttemptService.tryAcquire(username, clientIp)).isFalse();

        Set<String> keys = redisTemplate.keys("ecommerce:login:fail:*");
        assertThat(keys).isNotEmpty();
        String key = keys.iterator().next();
        assertThat(redisTemplate.getExpire(key, TimeUnit.SECONDS)).isGreaterThan(0);

        loginAttemptService.recordSuccess(username, clientIp);
        assertThat(loginAttemptService.tryAcquire(username, clientIp)).isTrue();
        loginAttemptService.recordSuccess(username, clientIp);
    }

    @Test
    void loginEndpointUsesSharedRedisLimiter() throws Exception {
        String username = "redis-login-http";
        User user = new User();
        user.setUsername(username);
        user.setPassword("Secret123");
        user.setEmail(username + "@example.com");
        user.setPhone("13800000000");
        user.setAddress("Redis Limit Test");
        userService.register(user);
        loginAttemptService.recordSuccess(username, "127.0.0.1");

        for (int i = 0; i < 4; i++) {
            mockMvc.perform(post("/api/user/login")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"username\":\"" + username + "\",\"password\":\"wrong-password\"}"))
                    .andExpect(status().isUnauthorized());
        }
        mockMvc.perform(post("/api/user/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"" + username + "\",\"password\":\"Secret123\"}"))
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.code").value("LOGIN_TOO_MANY_ATTEMPTS"));

        loginAttemptService.recordSuccess(username, "127.0.0.1");
        mockMvc.perform(post("/api/user/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"" + username + "\",\"password\":\"Secret123\"}"))
                .andExpect(status().isOk());
    }

    private void deleteCacheKeys() {
        for (String pattern : CLEAN_PATTERNS) {
            Set<String> keys = redisTemplate.keys(pattern);
            if (keys != null && !keys.isEmpty()) {
                redisTemplate.delete(keys);
            }
        }
    }

    private MockHttpSession adminSession(String username) {
        User user = new User();
        user.setUsername(username);
        user.setPassword("Secret123");
        user.setEmail(username + "@example.com");
        user.setPhone("13800000000");
        user.setAddress("Redis Test");
        userService.register(user);
        User stored = userMapper.findByUsername(username);
        stored.setRole(1);
        userMapper.update(stored);
        User admin = userMapper.findByUsername(username);
        admin.setPassword(null);
        MockHttpSession session = new MockHttpSession();
        session.setAttribute(CurrentUser.SESSION_KEY, admin);
        return session;
    }
}
