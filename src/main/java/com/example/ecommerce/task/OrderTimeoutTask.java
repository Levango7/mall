package com.example.ecommerce.task;

import com.example.ecommerce.cache.RedisDistributedLock;
import com.example.ecommerce.service.OrderTimeoutService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Duration;

/**
 * 定时扫描超时未支付订单并关单释放库存，作为 RabbitMQ 延迟消息的可靠兜底
 * （消息丢失、Broker 故障或发送退避期间由本任务保证最终关单）。
 * 多实例部署时通过 Redis 分布式锁保证同一时刻只有一个实例扫描，避免重复扫库；
 * 单笔关单本身带订单行锁与状态条件更新，重复执行仍保持幂等。
 * 默认每 60 秒执行一次，可通过 app.order.timeout-scan-interval-ms 调整。
 */
@Component
public class OrderTimeoutTask {
    private static final Logger log = LoggerFactory.getLogger(OrderTimeoutTask.class);
    private static final int BATCH_SIZE = 100;
    private static final String SCAN_LOCK_KEY = "order-timeout-scan";
    private static final Duration SCAN_LOCK_TTL = Duration.ofSeconds(30);

    private final OrderTimeoutService orderTimeoutService;
    private final RedisDistributedLock distributedLock;

    public OrderTimeoutTask(OrderTimeoutService orderTimeoutService, RedisDistributedLock distributedLock) {
        this.orderTimeoutService = orderTimeoutService;
        this.distributedLock = distributedLock;
    }

    @Scheduled(fixedDelayString = "${app.order.timeout-scan-interval-ms:60000}",
            initialDelayString = "${app.order.timeout-scan-initial-delay-ms:60000}")
    public void closeExpiredOrders() {
        String lockToken = distributedLock.tryAcquire(SCAN_LOCK_KEY, SCAN_LOCK_TTL);
        if (lockToken == null) {
            return;
        }
        try {
            orderTimeoutService.closeExpiredOrders(BATCH_SIZE);
        } catch (RuntimeException ex) {
            // 定时任务异常不能中断调度线程
            log.warn("订单超时扫描任务执行失败", ex);
        } finally {
            distributedLock.release(SCAN_LOCK_KEY, lockToken);
        }
    }
}
