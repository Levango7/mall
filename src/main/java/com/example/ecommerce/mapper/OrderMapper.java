package com.example.ecommerce.mapper;

import com.example.ecommerce.dto.DashboardOrderView;
import com.example.ecommerce.entity.Order;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.Collection;
import java.util.Date;
import java.util.List;

@Mapper
public interface OrderMapper {
    Order findById(Long id);
    List<Order> findByIds(@Param("ids") Collection<Long> ids);
    Order findByIdForUpdate(Long id);
    Order findByUserIdAndId(@Param("userId") Long userId, @Param("id") Long id);
    Order findByIdempotencyKey(@Param("userId") Long userId, @Param("idempotencyKey") String idempotencyKey);
    List<Order> findByUserId(Long userId);
    List<Order> findAll();
    List<Order> findPageByUserId(@Param("userId") Long userId, @Param("status") Integer status,
                                 @Param("offset") int offset, @Param("limit") int limit);
    long countByUserId(@Param("userId") Long userId, @Param("status") Integer status);
    List<Order> findPageAll(@Param("status") Integer status, @Param("userIdFilter") Long userIdFilter,
                            @Param("offset") int offset, @Param("limit") int limit);
    long countAll(@Param("status") Integer status, @Param("userIdFilter") Long userIdFilter);
    /** 经营概览：最近订单（含买家用户名） */
    List<DashboardOrderView> findRecentForDashboard(@Param("limit") int limit);
    /** 查询创建时间早于截止时间的待支付订单，用于超时关单扫描 */
    List<Long> findExpiredPendingOrderIds(@Param("expireBefore") Date expireBefore,
                                          @Param("limit") int limit);
    void insert(Order order);
    void update(Order order);
    int updateStatusIfCurrent(@Param("id") Long id, @Param("currentStatus") int currentStatus,
                              @Param("targetStatus") int targetStatus);
    int updateRecipient(@Param("id") Long id, @Param("userId") Long userId,
                        @Param("recipientName") String recipientName,
                        @Param("recipientPhone") String recipientPhone,
                        @Param("recipientAddress") String recipientAddress);
    int markShipped(@Param("id") Long id, @Param("currentStatus") int currentStatus,
                    @Param("targetStatus") int targetStatus,
                    @Param("shippingCompany") String shippingCompany,
                    @Param("shippingNo") String shippingNo);
    int markCompleted(@Param("id") Long id, @Param("currentStatus") int currentStatus,
                      @Param("targetStatus") int targetStatus);
    int markDeleted(@Param("id") Long id, @Param("userId") Long userId);
    void delete(Long id);
}
