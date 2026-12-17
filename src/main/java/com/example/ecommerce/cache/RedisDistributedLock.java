package com.example.ecommerce.cache;

import com.example.ecommerce.config.RedisAppProperties;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.List;
import java.util.UUID;

/**
 * 轻量 Redis 分布式锁（SET NX PX + Lua 校验 token 释放），用于多实例定时任务互斥。
 * Redis 关闭或故障时退化为"本地直接执行"：依赖业务侧行锁与状态条件更新保证幂等，不阻塞任务。
 */
@Component
public class RedisDistributedLock {
    private static final String LOCAL_TOKEN = "__LOCAL__";
    private static final DefaultRedisScript<Long> UNLOCK_SCRIPT = new DefaultRedisScript<>(
            "if redis.call('get', KEYS[1]) == ARGV[1] then return redis.call('del', KEYS[1]) else return 0 end",
            Long.class);

    private final StringRedisTemplate redisTemplate;
    private final RedisAppProperties properties;
    private final RedisCircuitBreaker circuitBreaker;

    public RedisDistributedLock(StringRedisTemplate redisTemplate, RedisAppProperties properties,
                                RedisCircuitBreaker circuitBreaker) {
        this.redisTemplate = redisTemplate;
        this.properties = properties;
        this.circuitBreaker = circuitBreaker;
    }

    /**
     * @return 锁 token；null 表示其他实例持有锁；Redis 不可用时返回本地降级 token
     */
    public String tryAcquire(String logicalKey, Duration ttl) {
        if (!properties.isEnabled() || !circuitBreaker.allowRequest()) {
            return LOCAL_TOKEN;
        }
        String key = key(logicalKey);
        String token = UUID.randomUUID().toString();
        try {
            boolean acquired = Boolean.TRUE.equals(
                    redisTemplate.opsForValue().setIfAbsent(key, token, ttl));
            circuitBreaker.recordSuccess();
            return acquired ? token : null;
        } catch (RuntimeException ex) {
            circuitBreaker.recordFailure(ex, "distributed-lock");
            return LOCAL_TOKEN;
        }
    }

    public void release(String logicalKey, String token) {
        if (token == null || LOCAL_TOKEN.equals(token) || !properties.isEnabled()) {
            return;
        }
        if (!circuitBreaker.allowRequest()) {
            return;
        }
        try {
            redisTemplate.execute(UNLOCK_SCRIPT, List.of(key(logicalKey)), token);
            circuitBreaker.recordSuccess();
        } catch (RuntimeException ex) {
            circuitBreaker.recordFailure(ex, "distributed-unlock");
        }
    }

    private String key(String logicalKey) {
        return properties.getKeyPrefix() + "lock:" + logicalKey;
    }
}
