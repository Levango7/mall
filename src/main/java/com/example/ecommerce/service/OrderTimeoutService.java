package com.example.ecommerce.service;

import com.example.ecommerce.entity.Order;

import java.util.Date;

/**
 * 订单超时关单：关闭超过支付时限仍未支付的订单，释放占用库存。
 */
public interface OrderTimeoutService {
    /** 扫描并关闭已超时的待支付订单，返回实际关闭数量 */
    int closeExpiredOrders(int batchSize);

    /**
     * 在独立事务中关闭指定订单（若仍为待支付且已超时）。
     *
     * @return true 表示本次成功关闭；false 表示无需关闭（未超时、状态已变化或订单不存在）
     */
    boolean closeIfExpired(Long orderId);

    /** 订单是否已超过支付时限 */
    boolean isExpired(Order order);

    /** 订单支付截止时间；创建时间缺失时返回 null */
    Date deadlineOf(Order order);
}
