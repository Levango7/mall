package com.example.ecommerce.mapper;

import com.example.ecommerce.dto.AdminReviewView;
import com.example.ecommerce.dto.ProductReviewView;
import com.example.ecommerce.entity.ProductReview;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.math.BigDecimal;
import java.util.Collection;
import java.util.Date;
import java.util.List;

@Mapper
public interface ProductReviewMapper {
    void insert(ProductReview review);

    List<AdminReviewView> findAdminPage(@Param("productId") Long productId,
                                        @Param("status") Integer status,
                                        @Param("keyword") String keyword,
                                        @Param("offset") int offset,
                                        @Param("limit") int limit);

    long countAdmin(@Param("productId") Long productId,
                    @Param("status") Integer status,
                    @Param("keyword") String keyword);

    AdminReviewView findAdminById(@Param("id") Long id);

    int updateStatus(@Param("id") Long id, @Param("status") Integer status);

    int updateReply(@Param("id") Long id,
                    @Param("replyContent") String replyContent,
                    @Param("replyTime") Date replyTime);

    ProductReview findById(@Param("id") Long id);

    ProductReview findByOrderItemIdAndUserId(@Param("orderItemId") Long orderItemId,
                                             @Param("userId") Long userId);

    List<ProductReview> findByOrderItemIdsAndUserId(
            @Param("orderItemIds") Collection<Long> orderItemIds,
            @Param("userId") Long userId);

    /** 批量查询订单明细对应的评价（订单明细全局唯一，无需再按用户过滤） */
    List<ProductReview> findByOrderItemIds(@Param("orderItemIds") Collection<Long> orderItemIds);

    List<ProductReviewView> findPageByProductId(@Param("productId") Long productId,
                                                @Param("offset") int offset,
                                                @Param("limit") int limit);

    long countByProductId(@Param("productId") Long productId);

    BigDecimal averageRatingByProductId(@Param("productId") Long productId);

    /** 统计公开展示且尚未得到商家回复的评价数 */
    long countUnrepliedVisible();
}
