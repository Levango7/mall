package com.example.ecommerce;

import com.example.ecommerce.dto.CreateOrderRequest;
import com.example.ecommerce.dto.OrderCreateView;
import com.example.ecommerce.dto.OrderStatus;
import com.example.ecommerce.entity.User;
import com.example.ecommerce.mapper.UserMapper;
import com.example.ecommerce.mq.OrderTimeoutPublisher;
import com.example.ecommerce.service.CartService;
import com.example.ecommerce.service.OrderService;
import com.example.ecommerce.service.UserService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.amqp.core.AmqpAdmin;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageDeliveryMode;
import org.springframework.amqp.core.MessagePostProcessor;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.function.BooleanSupplier;

import static com.example.ecommerce.config.RabbitTopologyConfig.ORDER_EXCHANGE;
import static com.example.ecommerce.config.RabbitTopologyConfig.QUEUE_TIMEOUT;
import static com.example.ecommerce.config.RabbitTopologyConfig.QUEUE_TIMEOUT_DELAY;
import static com.example.ecommerce.config.RabbitTopologyConfig.QUEUE_TIMEOUT_DLQ;
import static com.example.ecommerce.config.RabbitTopologyConfig.ROUTING_DELAY;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * 真实 RabbitMQ 4.4.2 集成验证：拓扑声明、持久化延迟消息、TTL+DLX 路由、手动 ACK 消费关单幂等、毒消息进死信队列。
 * 默认不随基线测试运行，需设置环境变量 RABBIT_TEST_ENABLED=true 并启动本地 RabbitMQ（端口 5672）。
 */
@SpringBootTest(properties = {
        "app.mq.enabled=true",
        "app.redis.enabled=false",
        "management.health.rabbit.enabled=false",
        "spring.rabbitmq.host=localhost",
        "spring.rabbitmq.port=5672",
        "spring.rabbitmq.username=ecommerce",
        "spring.rabbitmq.password=ecommerce_rabbit_2026",
        "spring.rabbitmq.virtual-host=/",
        "spring.rabbitmq.connection-timeout=2s",
        "spring.rabbitmq.publisher-confirm-type=correlated",
        "spring.rabbitmq.publisher-returns=true",
        "spring.rabbitmq.template.mandatory=true",
        "spring.rabbitmq.listener.simple.acknowledge-mode=manual",
        "spring.rabbitmq.listener.simple.default-requeue-rejected=false",
        "spring.rabbitmq.listener.simple.concurrency=1",
        "spring.rabbitmq.listener.simple.max-concurrency=2",
        "spring.rabbitmq.listener.simple.prefetch=10",
        "spring.rabbitmq.listener.simple.missing-queues-fatal=false",
        "spring.rabbitmq.listener.simple.retry.enabled=true",
        "spring.rabbitmq.listener.simple.retry.max-retries=2",
        "spring.rabbitmq.listener.simple.retry.initial-interval=200ms",
        "spring.rabbitmq.listener.simple.retry.multiplier=2",
        "spring.rabbitmq.listener.simple.retry.max-interval=1000ms",
        "spring.rabbitmq.listener.simple.retry.stateless=true",
        "app.order.timeout-minutes=30",
        "app.order.timeout-scan-interval-ms=3600000",
        "app.order.timeout-scan-initial-delay-ms=3600000"
})
@EnabledIfEnvironmentVariable(named = "RABBIT_TEST_ENABLED", matches = "true")
class RabbitFeatureIntegrationTest {
    @Autowired private OrderTimeoutPublisher publisher;
    @Autowired private RabbitTemplate rabbitTemplate;
    @Autowired private AmqpAdmin amqpAdmin;
    @Autowired private OrderService orderService;
    @Autowired private CartService cartService;
    @Autowired private UserService userService;
    @Autowired private UserMapper userMapper;
    @Autowired private JdbcTemplate jdbcTemplate;

    @BeforeEach
    void setUp() {
        jdbcTemplate.execute("TRUNCATE TABLE payment_notify_log, payment, order_item, \"order\", cart, \"user\""
                + " RESTART IDENTITY CASCADE");
        jdbcTemplate.update("UPDATE product SET stock = 100, status = 1 WHERE id = 1");
        purgeQueues();
    }

    @AfterEach
    void tearDown() {
        purgeQueues();
    }

    @Test
    void topologyDeclaredAndPublisherSendsPersistentDelayedMessage() {
        assertThat(amqpAdmin.getQueueInfo(QUEUE_TIMEOUT_DELAY)).isNotNull();
        assertThat(amqpAdmin.getQueueInfo(QUEUE_TIMEOUT)).isNotNull();
        assertThat(amqpAdmin.getQueueInfo(QUEUE_TIMEOUT_DLQ)).isNotNull();

        publisher.publishTimeout(12345L);

        Message delayed = rabbitTemplate.receive(QUEUE_TIMEOUT_DELAY, 5_000L);
        assertThat(delayed).isNotNull();
        assertThat(new String(delayed.getBody(), StandardCharsets.UTF_8)).isEqualTo("12345");
        assertThat(delayed.getMessageProperties().getExpiration())
                .isEqualTo(String.valueOf(30 * 60_000L + 2_000L));
        assertThat(delayed.getMessageProperties().getMessageId()).startsWith("order-timeout-12345-");
        assertThat(delayed.getMessageProperties().getHeaders()).containsKey("x-order-id");
    }

    @Test
    void delayedMessageRoutesThroughDeadLetterAndClosesExpiredOrderIdempotently() throws Exception {
        User user = createUser("rabbit-timeout");
        Long orderId = createOrder(user, "rabbit-timeout-000001");
        // 正常下单会发布 30 分钟延迟消息，先清空避免干扰本用例的短延迟消息
        purgeQueue(QUEUE_TIMEOUT_DELAY);
        markOrderExpired(orderId);
        assertThat(stockOf(1L)).isEqualTo(99);

        sendDelayedOrderTimeout(orderId, "300");

        awaitUntil(() -> orderStatus(orderId) == OrderStatus.CANCELLED, 10_000L);
        assertThat(stockOf(1L)).isEqualTo(100);

        // 重复投递同一订单消息：幂等确认，不重复回补库存
        sendDelayedOrderTimeout(orderId, "300");
        Thread.sleep(1_500L);
        assertThat(orderStatus(orderId)).isEqualTo(OrderStatus.CANCELLED);
        assertThat(stockOf(1L)).isEqualTo(100);
        assertThat(amqpAdmin.getQueueInfo(QUEUE_TIMEOUT_DLQ).getMessageCount()).isZero();
    }

    @Test
    void poisonMessageIsRejectedToDeadLetterQueue() {
        rabbitTemplate.convertAndSend(ORDER_EXCHANGE, ROUTING_DELAY, "not-a-number", (MessagePostProcessor) message -> {
            message.getMessageProperties().setExpiration("200");
            message.getMessageProperties().setDeliveryMode(MessageDeliveryMode.PERSISTENT);
            return message;
        });

        Message dead = rabbitTemplate.receive(QUEUE_TIMEOUT_DLQ, 8_000L);
        assertThat(dead).isNotNull();
        assertThat(new String(dead.getBody(), StandardCharsets.UTF_8)).isEqualTo("not-a-number");
    }

    private void sendDelayedOrderTimeout(Long orderId, String expirationMillis) {
        rabbitTemplate.convertAndSend(ORDER_EXCHANGE, ROUTING_DELAY, String.valueOf(orderId),
                (MessagePostProcessor) message -> {
                    message.getMessageProperties().setExpiration(expirationMillis);
                    message.getMessageProperties().setDeliveryMode(MessageDeliveryMode.PERSISTENT);
                    return message;
                });
    }

    private void purgeQueues() {
        purgeQueue(QUEUE_TIMEOUT_DELAY);
        purgeQueue(QUEUE_TIMEOUT);
        purgeQueue(QUEUE_TIMEOUT_DLQ);
    }

    private void purgeQueue(String queue) {
        try {
            amqpAdmin.purgeQueue(queue);
        } catch (RuntimeException ex) {
            // 队列尚未声明时忽略，连接建立后 RabbitAdmin 会自动声明
        }
    }

    private void awaitUntil(BooleanSupplier condition, long timeoutMillis) throws InterruptedException {
        long deadline = System.currentTimeMillis() + timeoutMillis;
        while (System.currentTimeMillis() < deadline) {
            if (condition.getAsBoolean()) {
                return;
            }
            Thread.sleep(100L);
        }
        assertThat(condition.getAsBoolean()).isTrue();
    }

    private User createUser(String username) {
        User user = new User();
        user.setUsername(username);
        user.setPassword("Secret123");
        user.setEmail(username + "@example.com");
        user.setPhone("13800000000");
        user.setAddress("Test Address");
        userService.register(user);
        return userMapper.findByUsername(username);
    }

    private Long createOrder(User user, String key) {
        cartService.addToCart(user.getId(), 1L, 1);
        Long cartId = jdbcTemplate.queryForObject(
                "SELECT id FROM cart WHERE user_id = ? AND product_id = 1", Long.class, user.getId());
        CreateOrderRequest request = new CreateOrderRequest();
        request.setCartIds(Collections.singletonList(cartId));
        request.setRecipientName("Rabbit User");
        request.setRecipientPhone("13800000000");
        request.setRecipientAddress("Rabbit Address");
        request.setIdempotencyKey(key);
        OrderCreateView view = orderService.createFromCart(user.getId(), request);
        return view.getOrderId();
    }

    private void markOrderExpired(Long orderId) {
        jdbcTemplate.update("UPDATE \"order\" SET create_time = CURRENT_TIMESTAMP - INTERVAL '31 minutes'"
                + " WHERE id = ?", orderId);
    }

    private int orderStatus(Long orderId) {
        Integer value = jdbcTemplate.queryForObject(
                "SELECT status FROM \"order\" WHERE id = ?", Integer.class, orderId);
        return value == null ? -1 : value;
    }

    private int stockOf(Long productId) {
        Integer value = jdbcTemplate.queryForObject(
                "SELECT stock FROM product WHERE id = ?", Integer.class, productId);
        return value == null ? -1 : value;
    }
}
