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
    OrderItem findById(Long id);
    OrderItem findByIdAndOrderIdForUpdate(@Param("id") Long id, @Param("orderId") Long orderId);
    int addRefundedAmounts(@Param("id") Long id,
                           @Param("quantity") int quantity,
                           @Param("amount") java.math.BigDecimal amount);
    void insert(OrderItem orderItem);
    void deleteByOrderId(Long orderId);
}
