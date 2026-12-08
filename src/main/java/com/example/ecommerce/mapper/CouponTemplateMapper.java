package com.example.ecommerce.mapper;

import com.example.ecommerce.entity.CouponTemplate;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.Collection;
import java.util.List;

@Mapper
public interface CouponTemplateMapper {
    CouponTemplate findById(Long id);
    CouponTemplate findByIdForUpdate(Long id);
    List<CouponTemplate> findByIds(@Param("ids") Collection<Long> ids);
    /** 发放中且处于领取时间窗内的券模板（含已领完，展示层再判断） */
    List<CouponTemplate> findActiveInReceiveWindow();
    /** 管理端模板列表；status 为空返回全部 */
    List<CouponTemplate> findAll(@Param("status") Integer status);
    int insert(CouponTemplate template);
    int updateStatus(@Param("id") Long id, @Param("status") int status);
    /** 原子占用发行量；返回 0 表示已领完、未开始或已结束 */
    int increaseIssued(@Param("id") Long id);
    /** 支付成功核销后累计已使用数量 */
    int increaseUsed(@Param("id") Long id);
    /** 全额退款退券后回退已使用数量 */
    int decreaseUsed(@Param("id") Long id);
}
