package com.example.ecommerce.cache;

import com.example.ecommerce.config.RedisAppProperties;
import com.example.ecommerce.mapper.ProductMapper;
import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.data.redis.connection.RedisStringCommands;
import org.springframework.data.redis.core.RedisCallback;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;

/**
 * 基于 Redis Bitmap 的商品 ID 布隆过滤器（多实例共享），用于在缓存未命中时拦截不存在的商品 ID，
 * 与"空结果短 TTL 缓存"一起防缓存穿透。
 * 过滤器只增不删：已删除商品会穿透到数据库并由空结果缓存兜底，不影响正确性。
 */
@Component
public class RedisBloomFilter {
    private static final Logger log = LoggerFactory.getLogger(RedisBloomFilter.class);
    private static final long RETRY_ACTIVATE_MILLIS = 30_000L;
    private static final DefaultRedisScript<Long> UNLOCK_SCRIPT = new DefaultRedisScript<>(
            "if redis.call('get', KEYS[1]) == ARGV[1] then return redis.call('del', KEYS[1]) else return 0 end",
            Long.class);

    private final StringRedisTemplate redisTemplate;
    private final RedisAppProperties properties;
    private final RedisCircuitBreaker circuitBreaker;
    private final ProductMapper productMapper;

    private final long numBits;
    private final int hashFunctions;
    private final byte[] bitsKey;
    private final String readyKey;
    private final String rebuildLockKey;

    private final AtomicBoolean ready = new AtomicBoolean(false);
    private final AtomicLong nextActivateAttemptAt = new AtomicLong();

    public RedisBloomFilter(StringRedisTemplate redisTemplate, RedisAppProperties properties,
                            RedisCircuitBreaker circuitBreaker, ProductMapper productMapper) {
        this.redisTemplate = redisTemplate;
        this.properties = properties;
        this.circuitBreaker = circuitBreaker;
        this.productMapper = productMapper;

        long expected = Math.max(properties.getBloomExpectedInsertions(), 1L);
        double fpp = properties.getBloomFalsePositiveRate();
        if (fpp <= 0d || fpp >= 1d) {
            fpp = 0.01d;
        }
        long computedBits = (long) Math.ceil(-expected * Math.log(fpp) / (Math.log(2d) * Math.log(2d)));
        this.numBits = Math.max(computedBits, 64L);
        int computedFunctions = (int) Math.round((double) numBits / expected * Math.log(2d));
        this.hashFunctions = Math.min(Math.max(computedFunctions, 1), 32);

        String prefix = properties.getKeyPrefix();
        this.bitsKey = (prefix + "bloom:product:bits").getBytes(StandardCharsets.UTF_8);
        this.readyKey = prefix + "bloom:product:ready";
        this.rebuildLockKey = prefix + "bloom:product:rebuild:lock";
    }

    @PostConstruct
    void logConfiguration() {
        log.info("商品布隆过滤器配置: enabled={}, bits={}, hashFunctions={}",
                isActive(), numBits, hashFunctions);
    }

    @EventListener(ApplicationReadyEvent.class)
    public void warmUpOnStartup() {
        tryWarmUp();
    }

    public boolean isActive() {
        return properties.isEnabled() && properties.isBloomEnabled();
    }

    /**
     * @return true 表示布隆过滤器判定该商品 ID 一定不存在（可跳过数据库查询）
     */
    public boolean isDefinitelyAbsent(Long productId) {
        if (productId == null || !isActive()) {
            return false;
        }
        if (!ready.get()) {
            activateOrWarmUp();
            if (!ready.get()) {
                // 过滤器尚未就绪时放行，回源数据库兜底，保证不产生假阴性
                return false;
            }
        }
        if (!circuitBreaker.allowRequest()) {
            return false;
        }
        try {
            List<Boolean> bits = readBits(productId);
            circuitBreaker.recordSuccess();
            for (Boolean bit : bits) {
                if (!Boolean.TRUE.equals(bit)) {
                    return true;
                }
            }
            return false;
        } catch (RuntimeException ex) {
            circuitBreaker.recordFailure(ex, "bloom-getbit");
            return false;
        }
    }

    /** 新增商品后在事务内尽快写入位图；失败时由空结果缓存兜底，位未写入前误判率仅略升 */
    public void addProductId(Long productId) {
        if (productId == null || !isActive() || !circuitBreaker.allowRequest()) {
            return;
        }
        try {
            writeBitPipeline(List.of(productId));
            circuitBreaker.recordSuccess();
        } catch (RuntimeException ex) {
            circuitBreaker.recordFailure(ex, "bloom-setbit");
        }
    }

    private void activateOrWarmUp() {
        long now = System.currentTimeMillis();
        long next = nextActivateAttemptAt.get();
        if (now < next) {
            return;
        }
        if (!nextActivateAttemptAt.compareAndSet(next, now + RETRY_ACTIVATE_MILLIS)) {
            return;
        }
        tryWarmUp();
    }

    private void tryWarmUp() {
        if (!isActive() || !circuitBreaker.allowRequest()) {
            return;
        }
        try {
            if (Boolean.TRUE.equals(redisTemplate.hasKey(readyKey))) {
                circuitBreaker.recordSuccess();
                ready.set(true);
                return;
            }
        } catch (RuntimeException ex) {
            circuitBreaker.recordFailure(ex, "bloom-ready-check");
            return;
        }

        String token = UUID.randomUUID().toString();
        boolean locked;
        try {
            locked = Boolean.TRUE.equals(redisTemplate.opsForValue().setIfAbsent(
                    rebuildLockKey, token, Duration.ofSeconds(60)));
            circuitBreaker.recordSuccess();
        } catch (RuntimeException ex) {
            circuitBreaker.recordFailure(ex, "bloom-lock");
            return;
        }
        if (!locked) {
            return;
        }
        try {
            if (Boolean.TRUE.equals(redisTemplate.hasKey(readyKey))) {
                ready.set(true);
                circuitBreaker.recordSuccess();
                return;
            }
            List<Long> ids = productMapper.findAllIds();
            if (ids != null && !ids.isEmpty()) {
                writeBitPipeline(ids);
            }
            redisTemplate.opsForValue().set(readyKey, "1");
            circuitBreaker.recordSuccess();
            ready.set(true);
            log.info("商品布隆过滤器预热完成: count={}, bits={}, hashFunctions={}",
                    ids == null ? 0 : ids.size(), numBits, hashFunctions);
        } catch (RuntimeException ex) {
            circuitBreaker.recordFailure(ex, "bloom-warmup");
        } finally {
            try {
                if (circuitBreaker.allowRequest()) {
                    redisTemplate.execute(UNLOCK_SCRIPT, List.of(rebuildLockKey), token);
                }
            } catch (RuntimeException ignored) {
                // 锁自带 TTL，释放失败会自动过期
            }
        }
    }

    private void writeBitPipeline(List<Long> productIds) {
        redisTemplate.executePipelined((RedisCallback<Object>) connection -> {
            RedisStringCommands commands = connection.stringCommands();
            for (Long productId : productIds) {
                for (long offset : offsets(productId)) {
                    commands.setBit(bitsKey, offset, true);
                }
            }
            return null;
        });
    }

    private List<Boolean> readBits(Long productId) {
        return redisTemplate.execute((RedisCallback<List<Boolean>>) connection -> {
            RedisStringCommands commands = connection.stringCommands();
            long[] offsets = offsets(productId);
            List<Boolean> results = new ArrayList<>(offsets.length);
            for (long offset : offsets) {
                results.add(commands.getBit(bitsKey, offset));
            }
            return results;
        });
    }

    /** 双哈希（SplitMix64 派生 h1/h2）定位 k 个位，避免引入额外布隆库依赖 */
    private long[] offsets(Long productId) {
        long value = productId;
        long h1 = splitMix64(value ^ 0x9E3779B97F4A7C15L);
        long h2 = splitMix64(value + 0xD1B54A32D192ED03L) | 1L;
        long[] offsets = new long[hashFunctions];
        for (int i = 0; i < hashFunctions; i++) {
            offsets[i] = Long.remainderUnsigned(h1 + (long) i * h2, numBits);
        }
        return offsets;
    }

    private static long splitMix64(long z) {
        z = (z ^ (z >>> 30)) * 0xBF58476D1CE4E5B9L;
        z = (z ^ (z >>> 27)) * 0x94D049BB133111EBL;
        return z ^ (z >>> 31);
    }
}
