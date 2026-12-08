package com.example.ecommerce.mapper;

import com.example.ecommerce.dto.AfterSaleTicketView;
import com.example.ecommerce.entity.AfterSaleTicket;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

@Mapper
public interface AfterSaleTicketMapper {
    void insert(AfterSaleTicket ticket);

    AfterSaleTicket findById(@Param("id") Long id);

    AfterSaleTicket findByTicketNo(@Param("ticketNo") String ticketNo);

    AfterSaleTicket findActiveByOrderItemId(@Param("orderItemId") Long orderItemId);

    AfterSaleTicketView findViewByTicketNo(@Param("ticketNo") String ticketNo);

    List<AfterSaleTicketView> findViewsByUserId(@Param("userId") Long userId);

    List<AfterSaleTicketView> findViewsByOrderIdAndUserId(@Param("orderId") Long orderId,
                                                          @Param("userId") Long userId);

    List<AfterSaleTicketView> findPageForAdmin(@Param("status") Integer status,
                                               @Param("type") Integer type,
                                               @Param("keyword") String keyword,
                                               @Param("offset") int offset,
                                               @Param("limit") int limit);

    long countForAdmin(@Param("status") Integer status,
                       @Param("type") Integer type,
                       @Param("keyword") String keyword);

    int updateStatus(@Param("id") Long id,
                     @Param("expectedStatus") int expectedStatus,
                     @Param("targetStatus") int targetStatus,
                     @Param("auditRemark") String auditRemark,
                     @Param("setAuditTime") boolean setAuditTime,
                     @Param("setCompleteTime") boolean setCompleteTime);

    int markPlatformIntervened(@Param("id") Long id, @Param("reason") String reason);
}
