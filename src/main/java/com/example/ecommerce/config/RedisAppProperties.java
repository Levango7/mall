package com.example.ecommerce.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Redis 缓存、布隆过滤器与降级策略配置。
 * Redis 只做读加速与共享状态，不保存唯一业务真相；故障时自动回源 PostgreSQL。
 */
@ConfigurationProperties(prefix = "app.redis")
public class RedisAppProperties {
    /** 总开关；关闭后缓存/布隆/登录限流走本地内存回退（测试与无 Redis 本地环境使用） */
    private boolean enabled = true;
    private String keyPrefix = "ecommerce:";

    /** 商品详情缓存 TTL（秒） */
    private long productDetailTtlSeconds = 600;
    /** 商品 SKU 视图缓存 TTL（秒） */
    private long productSkuTtlSeconds = 600;
    /** 启用中分类列表缓存 TTL（秒） */
    private long categoryActiveTtlSeconds = 1800;
    /** 空结果短缓存 TTL（秒），防止缓存穿透 */
    private long nullTtlSeconds = 30;
    /** TTL 随机抖动比例（0-0.9），避免缓存集中过期导致雪崩 */
    private double ttlJitterRatio = 0.15;
    /** 热点 Key 互斥重建锁 TTL（秒） */
    private long mutexTtlSeconds = 10;
    /** 未抢到重建锁时等待其他实例回填缓存的时长（毫秒） */
    private long mutexWaitMillis = 200;

    /** 商品 ID 布隆过滤器开关 */
    private boolean bloomEnabled = true;
    /** 布隆过滤器预计商品数量 */
    private long bloomExpectedInsertions = 200000;
    /** 布隆过滤器误判率 */
    private double bloomFalsePositiveRate = 0.01;

    /** Redis 故障熔断时长（毫秒）：熔断期间缓存/限流直接降级，避免每次请求等待超时 */
    private long circuitOpenMillis = 5000;

    public boolean isEnabled() { return enabled; }
    public void setEnabled(boolean enabled) { this.enabled = enabled; }

    public String getKeyPrefix() { return keyPrefix; }
    public void setKeyPrefix(String keyPrefix) { this.keyPrefix = keyPrefix == null ? "" : keyPrefix; }

    public long getProductDetailTtlSeconds() { return productDetailTtlSeconds; }
    public void setProductDetailTtlSeconds(long productDetailTtlSeconds) {
        this.productDetailTtlSeconds = productDetailTtlSeconds;
    }

    public long getProductSkuTtlSeconds() { return productSkuTtlSeconds; }
    public void setProductSkuTtlSeconds(long productSkuTtlSeconds) {
        this.productSkuTtlSeconds = productSkuTtlSeconds;
    }

    public long getCategoryActiveTtlSeconds() { return categoryActiveTtlSeconds; }
    public void setCategoryActiveTtlSeconds(long categoryActiveTtlSeconds) {
        this.categoryActiveTtlSeconds = categoryActiveTtlSeconds;
    }

    public long getNullTtlSeconds() { return nullTtlSeconds; }
    public void setNullTtlSeconds(long nullTtlSeconds) { this.nullTtlSeconds = nullTtlSeconds; }

    public double getTtlJitterRatio() { return ttlJitterRatio; }
    public void setTtlJitterRatio(double ttlJitterRatio) { this.ttlJitterRatio = ttlJitterRatio; }

    public long getMutexTtlSeconds() { return mutexTtlSeconds; }
    public void setMutexTtlSeconds(long mutexTtlSeconds) { this.mutexTtlSeconds = mutexTtlSeconds; }

    public long getMutexWaitMillis() { return mutexWaitMillis; }
    public void setMutexWaitMillis(long mutexWaitMillis) { this.mutexWaitMillis = mutexWaitMillis; }

    public boolean isBloomEnabled() { return bloomEnabled; }
    public void setBloomEnabled(boolean bloomEnabled) { this.bloomEnabled = bloomEnabled; }

    public long getBloomExpectedInsertions() { return bloomExpectedInsertions; }
    public void setBloomExpectedInsertions(long bloomExpectedInsertions) {
        this.bloomExpectedInsertions = bloomExpectedInsertions;
    }

    public double getBloomFalsePositiveRate() { return bloomFalsePositiveRate; }
    public void setBloomFalsePositiveRate(double bloomFalsePositiveRate) {
        this.bloomFalsePositiveRate = bloomFalsePositiveRate;
    }

    public long getCircuitOpenMillis() { return circuitOpenMillis; }
    public void setCircuitOpenMillis(long circuitOpenMillis) { this.circuitOpenMillis = circuitOpenMillis; }
}
