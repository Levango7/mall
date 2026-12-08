package com.example.ecommerce.service;

import com.example.ecommerce.dto.OrderLogisticsView;

public interface LogisticsService {
    /** 买家仅可查看自己的订单物流，管理员可查看全部 */
    OrderLogisticsView get(Long userId, Long orderId, boolean admin);
}
