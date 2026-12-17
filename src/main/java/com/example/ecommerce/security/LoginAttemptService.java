package com.example.ecommerce.security;

import com.example.ecommerce.cache.RedisCircuitBreaker;
import com.example.ecommerce.config.RedisAppProperties;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Service;
import org.springframework.util.DigestUtils;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

/**
 * 登录失败计数：按"用户名 + 来源 IP"临时锁定。
 * Redis 可用时使用 Lua 脚本原子占用额度，多实例共享限流状态；
 * Redis 不可用时熔断并回退到单机内存计数，保证登录接口不被缓存故障拖垮。
 */
@Service
public class LoginAttemptService {
    private static final int MAX_TRACKED_KEYS = 10_000;
    private static final long CLEANUP_INTERVAL = 256;
    private static final String LOGIN_FAIL_KEY_PREFIX = "login:fail:";

    /** 返回 1 允许本次校验并累计失败次数；返回 0 表示已锁定。窗口与锁定时长均为 ARGV[2] 毫秒 */
    private static final DefaultRedisScript<Long> ACQUIRE_SCRIPT = new DefaultRedisScript<>(
            "local key = KEYS[1]\n"
                    + "local now = tonumber(ARGV[1])\n"
                    + "local window = tonumber(ARGV[2])\n"
                    + "local maxFailures = tonumber(ARGV[3])\n"
                    + "local start = tonumber(redis.call('hget', key, 'start'))\n"
                    + "local failures = tonumber(redis.call('hget', key, 'failures')) or 0\n"
                    + "local lockedUntil = tonumber(redis.call('hget', key, 'locked')) or 0\n"
                    + "if lockedUntil > now then return 0 end\n"
                    + "if not start or start + window <= now then\n"
                    + "  start = now\n"
                    + "  failures = 0\n"
                    + "  lockedUntil = 0\n"
                    + "end\n"
                    + "failures = failures + 1\n"
                    + "if failures >= maxFailures then lockedUntil = now + window end\n"
                    + "redis.call('hset', key, 'start', start, 'failures', failures, 'locked', lockedUntil)\n"
                    + "redis.call('pexpire', key, window * 2)\n"
                    + "return 1",
            Long.class);

    private final Map<String, Attempt> attempts = new ConcurrentHashMap<>();
    private final AtomicLong operations = new AtomicLong();
    private final SecurityProperties properties;
    private final RedisAppProperties redisProperties;
    private final StringRedisTemplate redisTemplate;
    private final RedisCircuitBreaker circuitBreaker;

    public LoginAttemptService(SecurityProperties properties, RedisAppProperties redisProperties,
                               StringRedisTemplate redisTemplate, RedisCircuitBreaker circuitBreaker) {
        this.properties = properties;
        this.redisProperties = redisProperties;
        this.redisTemplate = redisTemplate;
        this.circuitBreaker = circuitBreaker;
    }

    /**
     * @return true 表示本次允许进行密码校验；false 表示已锁定或达到跟踪容量
     */
    public boolean tryAcquire(String username, String clientIp) {
        if (redisProperties.isEnabled() && circuitBreaker.allowRequest()) {
            try {
                Long result = redisTemplate.execute(ACQUIRE_SCRIPT,
                        List.of(redisKey(username, clientIp)),
                        String.valueOf(System.currentTimeMillis()),
                        String.valueOf(windowMillis()),
                        String.valueOf(properties.getLoginMaxFailures()));
                circuitBreaker.recordSuccess();
                return result != null && result == 1L;
            } catch (RuntimeException ex) {
                circuitBreaker.recordFailure(ex, "login-limit");
            }
        }
        return tryAcquireLocal(username, clientIp);
    }

    public void recordSuccess(String username, String clientIp) {
        if (redisProperties.isEnabled() && circuitBreaker.allowRequest()) {
            try {
                redisTemplate.delete(redisKey(username, clientIp));
                circuitBreaker.recordSuccess();
            } catch (RuntimeException ex) {
                circuitBreaker.recordFailure(ex, "login-reset");
            }
        }
        // 兜底清理本地计数，保证 Redis 故障切换前后不会残留旧失败次数
        attempts.remove(key(username, clientIp));
    }

    private boolean tryAcquireLocal(String username, String clientIp) {
        long now = System.currentTimeMillis();
        cleanupIfNeeded(now);
        String key = key(username, clientIp);
        if (attempts.size() >= MAX_TRACKED_KEYS && !attempts.containsKey(key)) {
            // 容量满时对新身份 fail-closed，且不淘汰仍在锁定的键，避免锁定被迭代顺序概率性解除。
            return false;
        }
        final boolean[] allowed = {true};
        attempts.compute(key, (ignored, previous) -> {
            Attempt current = previous;
            if (current != null && current.lockedUntil > now) {
                allowed[0] = false;
                return current;
            }
            if (current == null || current.windowStart + windowMillis() <= now) {
                current = new Attempt(now, 0, 0);
            }
            current.failures++;
            if (current.failures >= properties.getLoginMaxFailures()) {
                // 达到阈值的这一次仍允许校验；从下一次开始锁定
                current.lockedUntil = now + windowMillis();
            }
            return current;
        });
        return allowed[0];
    }

    private void cleanupIfNeeded(long now) {
        long count = operations.incrementAndGet();
        if (count % CLEANUP_INTERVAL != 0 && attempts.size() <= MAX_TRACKED_KEYS) {
            return;
        }
        attempts.entrySet().removeIf(entry -> entry.getValue().isExpired(now, windowMillis()));
    }

    private long windowMillis() {
        return Math.max(1, properties.getLoginWindowMinutes()) * 60_000L;
    }

    private String redisKey(String username, String clientIp) {
        // 用户名长度不受控，哈希后作为 Redis Key 避免超长键
        String digest = DigestUtils.md5DigestAsHex(key(username, clientIp).getBytes(StandardCharsets.UTF_8));
        return redisProperties.getKeyPrefix() + LOGIN_FAIL_KEY_PREFIX + digest;
    }

    private String key(String username, String clientIp) {
        return (username == null ? "" : username.trim().toLowerCase()) + '|' + (clientIp == null ? "" : clientIp);
    }

    private static final class Attempt {
        private final long windowStart;
        private int failures;
        private long lockedUntil;

        private Attempt(long windowStart, int failures, long lockedUntil) {
            this.windowStart = windowStart;
            this.failures = failures;
            this.lockedUntil = lockedUntil;
        }

        private boolean isExpired(long now, long windowMillis) {
            return lockedUntil <= now && windowStart + windowMillis <= now;
        }
    }
}
