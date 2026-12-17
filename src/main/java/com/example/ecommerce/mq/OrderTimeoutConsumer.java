package com.example.ecommerce.mq;

import com.example.ecommerce.config.RabbitTopologyConfig;
import com.example.ecommerce.service.OrderTimeoutService;
import com.rabbitmq.client.Channel;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.support.AmqpHeaders;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.messaging.handler.annotation.Header;
import org.springframework.stereotype.Component;

import java.io.IOException;

/**
 * 订单超时延迟消息消费者：
 * - 手动 ACK：业务成功后确认；重复投递由 closeIfExpired 幂等兜底；
 * - 毒消息（无法解析）直接拒绝进入死信队列；
 * - 数据库短暂故障抛出异常，由容器重试（默认 3 次退避）后拒绝进入死信队列。
 */
@Component
@ConditionalOnProperty(prefix = "app.mq", name = "enabled", havingValue = "true", matchIfMissing = true)
public class OrderTimeoutConsumer {
    private static final Logger log = LoggerFactory.getLogger(OrderTimeoutConsumer.class);

    private final OrderTimeoutService orderTimeoutService;

    public OrderTimeoutConsumer(OrderTimeoutService orderTimeoutService) {
        this.orderTimeoutService = orderTimeoutService;
    }

    @RabbitListener(queues = RabbitTopologyConfig.QUEUE_TIMEOUT)
    public void onOrderTimeoutMessage(String payload, Channel channel,
                                      @Header(AmqpHeaders.DELIVERY_TAG) long deliveryTag) throws IOException {
        Long orderId = parseOrderId(payload);
        if (orderId == null) {
            log.warn("收到无法解析的订单超时消息，拒绝并转入死信队列: payload={}", payload);
            channel.basicReject(deliveryTag, false);
            return;
        }
        // closeIfExpired 内部锁定订单行、校验待支付且已超时后才关单，天然幂等
        boolean closed = orderTimeoutService.closeIfExpired(orderId);
        channel.basicAck(deliveryTag, false);
        if (closed) {
            log.info("RabbitMQ 延迟消息关单完成: orderId={}", orderId);
        } else {
            log.debug("订单超时消息无需关单（已支付/已关闭/未超时）: orderId={}", orderId);
        }
    }

    private Long parseOrderId(String payload) {
        if (payload == null) {
            return null;
        }
        String value = payload.trim();
        if (value.isEmpty()) {
            return null;
        }
        try {
            long orderId = Long.parseLong(value);
            return orderId > 0 ? orderId : null;
        } catch (NumberFormatException ex) {
            return null;
        }
    }
}
