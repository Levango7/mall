package com.example.ecommerce.mapper;

import com.example.ecommerce.dto.FavoriteView;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

@Mapper
public interface ProductFavoriteMapper {
    /** 已收藏时静默忽略，保证重复点击不产生 500 */
    int insertIfAbsent(@Param("userId") Long userId, @Param("productId") Long productId);

    int delete(@Param("userId") Long userId, @Param("productId") Long productId);

    int countByUserAndProduct(@Param("userId") Long userId, @Param("productId") Long productId);

    List<FavoriteView> findPageByUserId(@Param("userId") Long userId,
                                        @Param("offset") int offset,
                                        @Param("limit") int limit);

    long countByUserId(@Param("userId") Long userId);
}
