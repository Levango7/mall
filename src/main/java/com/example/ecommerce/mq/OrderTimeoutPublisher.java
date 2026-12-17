package com.example.ecommerce.mq;

import com.example.ecommerce.config.MqAppProperties;
import com.example.ecommerce.config.RabbitTopologyConfig;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.core.MessageDeliveryMode;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.rabbit.connection.CorrelationData;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;

/**
 * 订单创建后发送延迟关单消息。
 * 发送失败绝不抛异常阻断下单：短时退避跳过发送，由 OrderTimeoutTask 数据库扫描兜底。
 */
@Component
public class OrderTimeoutPublisher {
    private static final Logger log = LoggerFactory.getLogger(OrderTimeoutPublisher.class);
    private static final long WARN_INTERVAL_MILLIS = 30_000L;

    private final RabbitTemplate rabbitTemplate;
    private final MqAppProperties mqProperties;
    private final long timeoutMillis;
    private final AtomicLong skipUntil = new AtomicLong();
    private final AtomicLong lastWarnAt = new AtomicLong();

    public OrderTimeoutPublisher(RabbitTemplate rabbitTemplate, MqAppProperties mqProperties,
                                 @Value("${app.order.timeout-minutes:30}") long timeoutMinutes) {
        this.rabbitTemplate = rabbitTemplate;
        this.mqProperties = mqProperties;
        this.timeoutMillis = Math.max(timeoutMinutes, 1) * 60_000L;
    }

    public void publishTimeout(Long orderId) {
        if (orderId == null || !mqProperties.isEnabled()) {
            return;
        }
        long now = System.currentTimeMillis();
        if (now < skipUntil.get()) {
            return;
        }
        long expirationMillis = timeoutMillis + Math.max(mqProperties.getTimeoutBufferMillis(), 0L);
        String messageId = "order-timeout-" + orderId + "-" + UUID.randomUUID();
        try {
            rabbitTemplate.convertAndSend(RabbitTopologyConfig.ORDER_EXCHANGE,
                    RabbitTopologyConfig.ROUTING_DELAY, String.valueOf(orderId), message -> {
                        MessageProperties props = message.getMessageProperties();
                        props.setExpiration(String.valueOf(expirationMillis));
                        props.setDeliveryMode(MessageDeliveryMode.PERSISTENT);
                        props.setContentType(MessageProperties.CONTENT_TYPE_TEXT_PLAIN);
                        props.setContentEncoding("UTF-8");
                        props.setMessageId(messageId);
                        props.setHeader("x-order-id", orderId);
                        return message;
                    }, new CorrelationData(messageId));
            skipUntil.set(0);
        } catch (RuntimeException ex) {
            skipUntil.set(now + Math.max(mqProperties.getPublishBackoffMillis(), 0L));
            logWarnThrottled(orderId, ex);
        }
    }

    private void logWarnThrottled(Long orderId, RuntimeException ex) {
        long now = System.currentTimeMillis();
        long last = lastWarnAt.get();
        if (now - last >= WARN_INTERVAL_MILLIS && lastWarnAt.compareAndSet(last, now)) {
            long backoff = Math.max(mqProperties.getPublishBackoffMillis(), 0L);
            log.warn("RabbitMQ 发送订单超时消息失败，{}ms 内暂停发送并依赖数据库扫描兜底: orderId={}, cause={}",
                    backoff, orderId, ex.toString());
        }
    }
}
