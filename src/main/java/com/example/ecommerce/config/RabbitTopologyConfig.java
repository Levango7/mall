package com.example.ecommerce.config;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.DirectExchange;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.QueueBuilder;
import org.springframework.amqp.rabbit.connection.ConnectionFactory;
import org.springframework.amqp.rabbit.core.RabbitAdmin;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.rabbitmq.autoconfigure.RabbitTemplateCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * RabbitMQ 4.4.2 订单超时拓扑（TTL + 死信路由，无需额外延迟插件）：
 * <pre>
 * 业务交换机 ecommerce.order.exchange --(order.timeout.delay)--> 延迟队列 ecommerce.order.timeout.delay
 *       延迟队列消息到期后经死信交换机 ecommerce.order.dlx --(order.timeout)--> 消费队列 ecommerce.order.timeout.queue
 *       消费队列重试耗尽/毒消息经死信交换机 ecommerce.order.dlx --(order.timeout.dead)--> 死信队列 ecommerce.order.timeout.dlq
 * </pre>
 * 所有队列与交换机均为持久化；消息默认持久化、按队列/消息 TTL 延迟。
 */
@Configuration
@ConditionalOnProperty(prefix = "app.mq", name = "enabled", havingValue = "true", matchIfMissing = true)
public class RabbitTopologyConfig {
    private static final Logger log = LoggerFactory.getLogger(RabbitTopologyConfig.class);

    public static final String ORDER_EXCHANGE = "ecommerce.order.exchange";
    public static final String ORDER_DEAD_LETTER_EXCHANGE = "ecommerce.order.dlx";
    public static final String QUEUE_TIMEOUT_DELAY = "ecommerce.order.timeout.delay";
    public static final String QUEUE_TIMEOUT = "ecommerce.order.timeout.queue";
    public static final String QUEUE_TIMEOUT_DLQ = "ecommerce.order.timeout.dlq";
    public static final String ROUTING_DELAY = "order.timeout.delay";
    public static final String ROUTING_TIMEOUT = "order.timeout";
    public static final String ROUTING_DEAD = "order.timeout.dead";

    @Bean
    public DirectExchange orderExchange() {
        return new DirectExchange(ORDER_EXCHANGE, true, false);
    }

    @Bean
    public DirectExchange orderDeadLetterExchange() {
        return new DirectExchange(ORDER_DEAD_LETTER_EXCHANGE, true, false);
    }

    @Bean
    public Queue orderTimeoutDelayQueue() {
        // 不设置队列级 x-message-ttl，使用每条消息的 expiration，避免改超时配置后队列参数冲突
        return QueueBuilder.durable(QUEUE_TIMEOUT_DELAY)
                .deadLetterExchange(ORDER_DEAD_LETTER_EXCHANGE)
                .deadLetterRoutingKey(ROUTING_TIMEOUT)
                .build();
    }

    @Bean
    public Queue orderTimeoutQueue() {
        return QueueBuilder.durable(QUEUE_TIMEOUT)
                .deadLetterExchange(ORDER_DEAD_LETTER_EXCHANGE)
                .deadLetterRoutingKey(ROUTING_DEAD)
                .build();
    }

    @Bean
    public Queue orderTimeoutDlq() {
        return QueueBuilder.durable(QUEUE_TIMEOUT_DLQ).build();
    }

    @Bean
    public Binding orderTimeoutDelayBinding(Queue orderTimeoutDelayQueue, DirectExchange orderExchange) {
        return BindingBuilder.bind(orderTimeoutDelayQueue).to(orderExchange).with(ROUTING_DELAY);
    }

    @Bean
    public Binding orderTimeoutBinding(Queue orderTimeoutQueue, DirectExchange orderDeadLetterExchange) {
        return BindingBuilder.bind(orderTimeoutQueue).to(orderDeadLetterExchange).with(ROUTING_TIMEOUT);
    }

    @Bean
    public Binding orderTimeoutDlqBinding(Queue orderTimeoutDlq, DirectExchange orderDeadLetterExchange) {
        return BindingBuilder.bind(orderTimeoutDlq).to(orderDeadLetterExchange).with(ROUTING_DEAD);
    }

    /** Broker 暂时不可用或队列参数演进时不让声明异常拖垮应用启动 */
    @Bean
    public RabbitAdmin rabbitAdmin(ConnectionFactory connectionFactory) {
        RabbitAdmin admin = new RabbitAdmin(connectionFactory);
        admin.setIgnoreDeclarationExceptions(true);
        return admin;
    }

    /** 发布确认与无法路由退回日志：异步失败不阻塞下单，由数据库扫描兜底 */
    @Bean
    public RabbitTemplateCustomizer orderTimeoutRabbitTemplateCustomizer() {
        return template -> {
            template.setConfirmCallback((correlationData, ack, cause) -> {
                if (ack) {
                    log.debug("RabbitMQ 消息已确认: id={}", correlationData == null ? null : correlationData.getId());
                } else {
                    log.error("RabbitMQ 消息发布未确认（等待数据库扫描兜底）: id={}, cause={}",
                            correlationData == null ? null : correlationData.getId(), cause);
                }
            });
            template.setReturnsCallback(returned -> log.error(
                    "RabbitMQ 消息无法路由被退回（等待数据库扫描兜底）: exchange={}, routingKey={}, replyCode={}, replyText={}",
                    returned.getExchange(), returned.getRoutingKey(), returned.getReplyCode(), returned.getReplyText()));
        };
    }
}
