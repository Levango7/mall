package com.example.ecommerce.mapper;

import com.example.ecommerce.entity.Order;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

@Mapper
public interface OrderMapper {
    Order findById(Long id);
    Order findByIdForUpdate(Long id);
    Order findByUserIdAndId(@Param("userId") Long userId, @Param("id") Long id);
    Order findByIdempotencyKey(@Param("userId") Long userId, @Param("idempotencyKey") String idempotencyKey);
    List<Order> findByUserId(Long userId);
    List<Order> findAll();
    void insert(Order order);
    void update(Order order);
    int updateStatusIfCurrent(@Param("id") Long id, @Param("currentStatus") int currentStatus,
                              @Param("targetStatus") int targetStatus);
    void delete(Long id);
}
