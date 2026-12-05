package com.example.ecommerce.mapper;

import com.example.ecommerce.entity.OrderItem;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.Collection;
import java.util.List;

@Mapper
public interface OrderItemMapper {
    List<OrderItem> findByOrderId(Long orderId);
    List<OrderItem> findByOrderIds(@Param("orderIds") Collection<Long> orderIds);
    void insert(OrderItem orderItem);
    void deleteByOrderId(Long orderId);
}
