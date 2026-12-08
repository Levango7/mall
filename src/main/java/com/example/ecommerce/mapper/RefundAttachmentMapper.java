package com.example.ecommerce.mapper;

import com.example.ecommerce.entity.RefundAttachment;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.Collection;
import java.util.List;

@Mapper
public interface RefundAttachmentMapper {
    void insert(RefundAttachment attachment);

    List<RefundAttachment> findByRefundId(@Param("refundId") Long refundId);

    List<RefundAttachment> findByRefundIds(@Param("refundIds") Collection<Long> refundIds);

    RefundAttachment findByIdAndRefundId(@Param("id") Long id, @Param("refundId") Long refundId);

    /** 统计凭证数量，用于限制单笔售后的上传个数 */
    int countByRefundId(@Param("refundId") Long refundId);

    /** 按退款单归属删除凭证，避免跨单误删 */
    int deleteByIdAndRefundId(@Param("id") Long id, @Param("refundId") Long refundId);
}
