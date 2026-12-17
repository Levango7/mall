package com.example.ecommerce.cache;

import com.example.ecommerce.config.RedisAppProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.util.concurrent.atomic.AtomicLong;

/**
 * 轻量熔断器：Redis 连续失败后短时打开，期间缓存/布隆/限流直接走本地降级，
 * 避免每个请求都等待连接超时拖垮线程。到期后自动放行一次探测请求。
 */
@Component
public class RedisCircuitBreaker {
    private static final Logger log = LoggerFactory.getLogger(RedisCircuitBreaker.class);
    private static final long WARN_INTERVAL_MILLIS = 30_000L;

    private final RedisAppProperties properties;
    private final AtomicLong openUntil = new AtomicLong();
    private final AtomicLong lastWarnAt = new AtomicLong();

    public RedisCircuitBreaker(RedisAppProperties properties) {
        this.properties = properties;
    }

    public boolean allowRequest() {
        return !properties.isEnabled() || System.currentTimeMillis() >= openUntil.get();
    }

    public void recordSuccess() {
        openUntil.set(0);
    }

    public void recordFailure(Throwable ex, String operation) {
        long now = System.currentTimeMillis();
        openUntil.set(now + Math.max(properties.getCircuitOpenMillis(), 0));
        long last = lastWarnAt.get();
        if (now - last >= WARN_INTERVAL_MILLIS && lastWarnAt.compareAndSet(last, now)) {
            log.warn("Redis 调用失败，已降级 {}ms（操作={}）：{}",
                    properties.getCircuitOpenMillis(), operation, ex.toString());
        }
    }
}
