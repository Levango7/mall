package com.example.ecommerce.mapper;

import com.example.ecommerce.dto.UserCouponView;
import com.example.ecommerce.entity.UserCoupon;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.math.BigDecimal;
import java.util.Collection;
import java.util.List;
import java.util.Map;

@Mapper
public interface UserCouponMapper {
    void insert(UserCoupon userCoupon);
    UserCoupon findById(Long id);
    /** 下单时锁定用户券行，串行化同一张券的使用 */
    UserCoupon findByIdAndUserIdForUpdate(@Param("id") Long id, @Param("userId") Long userId);
    /** 按订单锁定状态查询用户券（status 0 未用 / 1 锁定 / 2 已用） */
    UserCoupon findByOrderIdAndStatusForUpdate(@Param("orderId") Long orderId, @Param("status") int status);
    int countByTemplateIdAndUserId(@Param("templateId") Long templateId,
                                   @Param("userId") Long userId);
    /** 批量统计用户在各券模板下已领取数量（templateId -> claimed） */
    List<Map<String, Object>> countByTemplateIdsAndUserId(
            @Param("templateIds") Collection<Long> templateIds,
            @Param("userId") Long userId);
    /** 查询用户当前可用的优惠券（未使用且在有效期内） */
    List<UserCoupon> findAvailableByUserId(Long userId);
    /** 我的优惠券列表（含模板展示信息） */
    List<UserCouponView> findDetailByUserId(Long userId);
    /** 未使用 -> 已锁定，并绑定订单 */
    int lockForOrder(@Param("id") Long id, @Param("orderId") Long orderId,
                     @Param("discountAmount") BigDecimal discountAmount);
    /** 已锁定 -> 未使用，解除订单绑定（取消/超时关单） */
    int release(@Param("id") Long id);
    /** 已锁定 -> 已使用（支付成功核销） */
    int markUsed(@Param("id") Long id);
    /** 已使用 -> 未使用/过期（全额退款退券）；status 传 0 或 3 */
    int returnForRefund(@Param("id") Long id, @Param("status") int status);
    void insertEventLog(@Param("userCouponId") Long userCouponId,
                        @Param("couponNo") String couponNo,
                        @Param("userId") Long userId,
                        @Param("templateId") Long templateId,
                        @Param("orderId") Long orderId,
                        @Param("action") String action,
                        @Param("remark") String remark);
}
