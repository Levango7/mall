package com.example.ecommerce.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * RabbitMQ 异步消息配置：订单超时延迟消息为主，数据库定时扫描兜底。
 */
@ConfigurationProperties(prefix = "app.mq")
public class MqAppProperties {
    /** 消息队列总开关；关闭后不启动监听、不发送消息，订单超时仅依赖数据库定时扫描 */
    private boolean enabled = true;

    /** 发送失败后的熔断退避时长（毫秒）：期间跳过发送，直接由数据库扫描兜底，避免每笔下单都等待连接超时 */
    private long publishBackoffMillis = 10000;

    /** 延迟消息在订单超时时间基础上额外延后的缓冲（毫秒），确保消费时订单一定已过期 */
    private long timeoutBufferMillis = 2000;

    public boolean isEnabled() { return enabled; }
    public void setEnabled(boolean enabled) { this.enabled = enabled; }

    public long getPublishBackoffMillis() { return publishBackoffMillis; }
    public void setPublishBackoffMillis(long publishBackoffMillis) {
        this.publishBackoffMillis = publishBackoffMillis;
    }

    public long getTimeoutBufferMillis() { return timeoutBufferMillis; }
    public void setTimeoutBufferMillis(long timeoutBufferMillis) {
        this.timeoutBufferMillis = timeoutBufferMillis;
    }
}
