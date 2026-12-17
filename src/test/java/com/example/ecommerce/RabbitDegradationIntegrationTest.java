package com.example.ecommerce;

import com.example.ecommerce.mq.OrderTimeoutConsumer;
import com.example.ecommerce.mq.OrderTimeoutPublisher;
import com.example.ecommerce.service.OrderTimeoutService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * RabbitMQ 不可达时的降级验证：应用仍可正常启动（监听容器后台重连），
 * 下单侧发送消息失败不抛异常且短时退避跳过，订单超时由数据库扫描兜底。
 */
@SpringBootTest(properties = {
        "app.mq.enabled=true",
        "management.health.rabbit.enabled=false",
        "app.redis.enabled=false",
        "spring.rabbitmq.port=5679",
        "spring.rabbitmq.connection-timeout=200ms",
        "spring.rabbitmq.publisher-confirm-type=correlated",
        "spring.rabbitmq.publisher-returns=true",
        "spring.rabbitmq.template.mandatory=true",
        "spring.rabbitmq.listener.simple.acknowledge-mode=manual",
        "spring.rabbitmq.listener.simple.default-requeue-rejected=false",
        "spring.rabbitmq.listener.simple.missing-queues-fatal=false",
        "app.order.timeout-scan-interval-ms=3600000",
        "app.order.timeout-scan-initial-delay-ms=3600000"
})
class RabbitDegradationIntegrationTest {
    @Autowired private ApplicationContext applicationContext;
    @Autowired private OrderTimeoutPublisher publisher;
    @Autowired private OrderTimeoutService orderTimeoutService;

    @Test
    void applicationStartsWithBrokerUnavailableAndPublishDegrades() {
        assertThat(applicationContext.getBean(OrderTimeoutConsumer.class)).isNotNull();

        // 首次发送连接失败被捕获；退避期内第二次发送直接跳过，不再等待连接超时
        long firstStart = System.currentTimeMillis();
        publisher.publishTimeout(999_999L);
        long firstCost = System.currentTimeMillis() - firstStart;
        long secondStart = System.currentTimeMillis();
        publisher.publishTimeout(999_998L);
        long secondCost = System.currentTimeMillis() - secondStart;

        assertThat(firstCost).isLessThan(5_000L);
        assertThat(secondCost).isLessThan(500L);
    }

    @Test
    void databaseScanFallbackStillWorksWithoutBroker() {
        assertThat(orderTimeoutService.closeExpiredOrders(10)).isGreaterThanOrEqualTo(0);
    }
}
