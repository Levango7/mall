package com.example.ecommerce.mapper;

import com.example.ecommerce.entity.RefundItem;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.Collection;
import java.util.List;

@Mapper
public interface RefundItemMapper {
    void insert(RefundItem item);

    List<RefundItem> findByRefundId(Long refundId);

    List<RefundItem> findByRefundIds(@Param("refundIds") Collection<Long> refundIds);

    /** 统计订单明细在“待审批/退款中/待退货/待收货”状态下的在途数量 */
    int sumInflightQuantityByOrderItemId(@Param("orderItemId") Long orderItemId);

    /** 查询单个订单各明细的在途数量，返回 orderItemId -> quantity */
    List<java.util.Map<String, Object>> sumInflightQuantitiesByOrderId(@Param("orderId") Long orderId);

    /** 查询单个订单各明细的在途金额，返回 orderItemId -> amount */
    List<java.util.Map<String, Object>> sumInflightAmountsByOrderId(@Param("orderId") Long orderId);

    /** 批量查询多个订单明细的在途数量，返回 orderItemId -> quantity */
    List<java.util.Map<String, Object>> sumInflightQuantitiesByOrderIds(
            @Param("orderIds") Collection<Long> orderIds);

    /** 批量查询多个订单明细的在途金额，返回 orderItemId -> amount */
    List<java.util.Map<String, Object>> sumInflightAmountsByOrderIds(
            @Param("orderIds") Collection<Long> orderIds);
}
