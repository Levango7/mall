package com.example.ecommerce.cache;

import com.example.ecommerce.config.RedisAppProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

/**
 * Cache-Aside 通用模板，内置：
 * 1) 空结果短 TTL 缓存（NULL_SENTINEL）防缓存穿透；
 * 2) 布隆过滤器前置拦截（由调用方提供 definitelyAbsent 判定）；
 * 3) 互斥锁重建热点 Key 防缓存击穿（Redis SET NX + Lua 安全释放）；
 * 4) TTL 随机抖动防缓存雪崩；
 * 5) Redis 故障熔断并回源数据库，读路径不因缓存故障中断。
 */
@Component
public class RedisCacheTemplate {
    public static final String NULL_SENTINEL = "__EC_NULL__";

    private static final Logger log = LoggerFactory.getLogger(RedisCacheTemplate.class);
    private static final DefaultRedisScript<Long> UNLOCK_SCRIPT = new DefaultRedisScript<>(
            "if redis.call('get', KEYS[1]) == ARGV[1] then return redis.call('del', KEYS[1]) else return 0 end",
            Long.class);
    private static final long MUTEX_POLL_MILLIS = 20L;

    private final StringRedisTemplate redisTemplate;
    private final ObjectMapper objectMapper;
    private final RedisAppProperties properties;
    private final RedisCircuitBreaker circuitBreaker;

    public RedisCacheTemplate(StringRedisTemplate redisTemplate, ObjectMapper objectMapper,
                              RedisAppProperties properties, RedisCircuitBreaker circuitBreaker) {
        this.redisTemplate = redisTemplate;
        this.objectMapper = objectMapper;
        this.properties = properties;
        this.circuitBreaker = circuitBreaker;
    }

    public boolean isEnabled() {
        return properties.isEnabled();
    }

    public String key(String logicalKey) {
        return properties.getKeyPrefix() + logicalKey;
    }

    public <T> T getOrLoad(String logicalKey, TypeReference<T> type, long ttlSeconds,
                           Supplier<T> loader, BooleanSupplier definitelyAbsent) {
        if (!properties.isEnabled()) {
            return loader.get();
        }
        String cacheKey = key(logicalKey);
        Lookup<T> first = read(cacheKey, type);
        if (first.state == LookupState.HIT) {
            return first.value;
        }
        if (first.state == LookupState.UNAVAILABLE) {
            return loader.get();
        }
        if (definitelyAbsent != null && definitelyAbsent.getAsBoolean()) {
            // 布隆过滤器判定一定不存在：直接返回空，不回源也不再写入缓存（避免随机 ID 占满内存）
            return null;
        }
        return loadWithMutex(logicalKey, cacheKey, type, ttlSeconds, loader);
    }

    public void evict(String... logicalKeys) {
        if (!properties.isEnabled() || logicalKeys == null || logicalKeys.length == 0) {
            return;
        }
        List<String> keys = new ArrayList<>(logicalKeys.length);
        for (String logicalKey : logicalKeys) {
            keys.add(key(logicalKey));
        }
        runAfterCommit(() -> deleteKeys(keys));
    }

    private <T> T loadWithMutex(String logicalKey, String cacheKey, TypeReference<T> type,
                                long ttlSeconds, Supplier<T> loader) {
        String mutexKey = properties.getKeyPrefix() + "lock:" + logicalKey;
        String token = UUID.randomUUID().toString();
        boolean locked;
        try {
            locked = Boolean.TRUE.equals(redisTemplate.opsForValue().setIfAbsent(
                    mutexKey, token, Duration.ofSeconds(Math.max(properties.getMutexTtlSeconds(), 1))));
            circuitBreaker.recordSuccess();
        } catch (RuntimeException ex) {
            circuitBreaker.recordFailure(ex, "lock");
            return loader.get();
        }

        if (!locked) {
            // 其他实例正在重建：短暂等待缓存回填，超时则直接回源，避免无限阻塞
            long deadline = System.currentTimeMillis() + Math.max(properties.getMutexWaitMillis(), 0);
            while (System.currentTimeMillis() < deadline) {
                sleepQuietly();
                Lookup<T> waited = read(cacheKey, type);
                if (waited.state == LookupState.HIT) {
                    return waited.value;
                }
                if (waited.state == LookupState.UNAVAILABLE) {
                    break;
                }
            }
            return loader.get();
        }

        try {
            Lookup<T> second = read(cacheKey, type);
            if (second.state == LookupState.HIT) {
                return second.value;
            }
            T value = loader.get();
            write(cacheKey, value, ttlSeconds);
            return value;
        } finally {
            unlock(mutexKey, token);
        }
    }

    private <T> Lookup<T> read(String cacheKey, TypeReference<T> type) {
        if (!circuitBreaker.allowRequest()) {
            return Lookup.unavailable();
        }
        String raw;
        try {
            raw = redisTemplate.opsForValue().get(cacheKey);
            circuitBreaker.recordSuccess();
        } catch (RuntimeException ex) {
            circuitBreaker.recordFailure(ex, "get");
            return Lookup.unavailable();
        }
        if (raw == null) {
            return Lookup.miss();
        }
        if (NULL_SENTINEL.equals(raw)) {
            return Lookup.hit(null);
        }
        try {
            return Lookup.hit(objectMapper.readValue(raw, type));
        } catch (RuntimeException ex) {
            // 历史脏数据或结构变更导致的解析失败按未命中处理，由下一次重建覆盖
            log.warn("缓存反序列化失败，按未命中处理: key={}", cacheKey);
            return Lookup.miss();
        }
    }

    private void write(String cacheKey, Object value, long ttlSeconds) {
        if (!circuitBreaker.allowRequest()) {
            return;
        }
        String payload;
        try {
            payload = value == null ? NULL_SENTINEL : objectMapper.writeValueAsString(value);
        } catch (RuntimeException ex) {
            log.warn("缓存序列化失败，跳过写入: key={}", cacheKey);
            return;
        }
        long baseTtl = value == null ? properties.getNullTtlSeconds() : ttlSeconds;
        long ttl = jitteredTtl(baseTtl);
        try {
            redisTemplate.opsForValue().set(cacheKey, payload, Duration.ofSeconds(ttl));
            circuitBreaker.recordSuccess();
        } catch (RuntimeException ex) {
            circuitBreaker.recordFailure(ex, "set");
        }
    }

    private void deleteKeys(List<String> keys) {
        if (!circuitBreaker.allowRequest()) {
            return;
        }
        try {
            redisTemplate.delete(keys);
            circuitBreaker.recordSuccess();
        } catch (RuntimeException ex) {
            circuitBreaker.recordFailure(ex, "delete");
        }
    }

    private void unlock(String mutexKey, String token) {
        if (!circuitBreaker.allowRequest()) {
            return;
        }
        try {
            redisTemplate.execute(UNLOCK_SCRIPT, List.of(mutexKey), token);
            circuitBreaker.recordSuccess();
        } catch (RuntimeException ex) {
            circuitBreaker.recordFailure(ex, "unlock");
        }
    }

    private long jitteredTtl(long baseTtlSeconds) {
        long base = Math.max(baseTtlSeconds, 1L);
        double ratio = Math.min(Math.max(properties.getTtlJitterRatio(), 0d), 0.9d);
        if (ratio == 0d) {
            return base;
        }
        double factor = 1d + (ThreadLocalRandom.current().nextDouble() * 2d - 1d) * ratio;
        return Math.max(1L, Math.round(base * factor));
    }

    /**
     * 写路径缓存失效：存在事务时在提交后执行，避免"先删缓存、事务未提交时被并发读回填旧值"。
     */
    private void runAfterCommit(Runnable action) {
        if (TransactionSynchronizationManager.isSynchronizationActive()
                && TransactionSynchronizationManager.isActualTransactionActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    action.run();
                }
            });
        } else {
            action.run();
        }
    }

    private void sleepQuietly() {
        try {
            Thread.sleep(MUTEX_POLL_MILLIS);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
        }
    }

    private enum LookupState { HIT, MISS, UNAVAILABLE }

    private static final class Lookup<T> {
        private final LookupState state;
        private final T value;

        private Lookup(LookupState state, T value) {
            this.state = state;
            this.value = value;
        }

        private static <T> Lookup<T> hit(T value) {
            return new Lookup<>(LookupState.HIT, value);
        }

        private static <T> Lookup<T> miss() {
            return new Lookup<>(LookupState.MISS, null);
        }

        private static <T> Lookup<T> unavailable() {
            return new Lookup<>(LookupState.UNAVAILABLE, null);
        }
    }
}
