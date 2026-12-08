package com.example.ecommerce.mapper;

import com.example.ecommerce.entity.RefundAuditLog;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

@Mapper
public interface RefundAuditLogMapper {
    void insert(RefundAuditLog log);

    /** 按退款单正序返回完整操作时间线 */
    List<RefundAuditLog> findByRefundId(@Param("refundId") Long refundId);

    /** 按订单正序返回该订单下所有售后的操作时间线 */
    List<RefundAuditLog> findByOrderId(@Param("orderId") Long orderId);
}
