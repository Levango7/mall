package com.example.ecommerce.mapper;

import com.example.ecommerce.dto.ProductReviewView;
import com.example.ecommerce.entity.ProductReview;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.math.BigDecimal;
import java.util.Collection;
import java.util.List;

@Mapper
public interface ProductReviewMapper {
    void insert(ProductReview review);

    ProductReview findById(@Param("id") Long id);

    ProductReview findByOrderItemIdAndUserId(@Param("orderItemId") Long orderItemId,
                                             @Param("userId") Long userId);

    List<ProductReview> findByOrderItemIdsAndUserId(
            @Param("orderItemIds") Collection<Long> orderItemIds,
            @Param("userId") Long userId);

    List<ProductReviewView> findPageByProductId(@Param("productId") Long productId,
                                                @Param("offset") int offset,
                                                @Param("limit") int limit);

    long countByProductId(@Param("productId") Long productId);

    BigDecimal averageRatingByProductId(@Param("productId") Long productId);
}
