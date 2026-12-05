package com.example.ecommerce.security;

import org.springframework.stereotype.Service;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

/**
 * 单机内存登录失败计数：按"用户名 + 来源 IP"临时锁定。
 * 每次密码校验前原子占用一次尝试额度，避免"先查询、后计数"被并发请求绕过。
 * 多实例部署时应替换为 Redis 或网关级限流。
 */
@Service
public class LoginAttemptService {
    private static final int MAX_TRACKED_KEYS = 10_000;
    private static final long CLEANUP_INTERVAL = 256;

    private final Map<String, Attempt> attempts = new ConcurrentHashMap<>();
    private final AtomicLong operations = new AtomicLong();
    private final SecurityProperties properties;

    public LoginAttemptService(SecurityProperties properties) {
        this.properties = properties;
    }

    /**
     * @return true 表示本次允许进行密码校验；false 表示已锁定或达到跟踪容量
     */
    public boolean tryAcquire(String username, String clientIp) {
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

    public void recordSuccess(String username, String clientIp) {
        attempts.remove(key(username, clientIp));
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
