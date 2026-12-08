package com.example.ecommerce.mapper;

import com.example.ecommerce.entity.Cart;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.Collection;
import java.util.List;

@Mapper
public interface CartMapper {
    Cart findById(Long id);
    Cart findByIdAndUserId(@Param("id") Long id, @Param("userId") Long userId);
    List<Cart> findByUserId(Long userId);
    List<Cart> findByUserIdAndIds(@Param("userId") Long userId, @Param("ids") Collection<Long> ids);
    Cart findByUserIdAndProductId(@Param("userId") Long userId, @Param("productId") Long productId);
    Cart findByUserIdAndSkuId(@Param("userId") Long userId, @Param("skuId") Long skuId);
    void insert(Cart cart);
    int increaseQuantity(@Param("userId") Long userId, @Param("productId") Long productId,
                         @Param("quantity") int quantity);
    int increaseQuantityBySku(@Param("userId") Long userId, @Param("skuId") Long skuId,
                              @Param("quantity") int quantity);
    int updateByIdAndUserId(@Param("id") Long id, @Param("userId") Long userId,
                            @Param("quantity") int quantity);
    /** 切换购物车项规格 */
    int updateSku(@Param("id") Long id, @Param("userId") Long userId,
                  @Param("skuId") Long skuId);
    /** 购物车商品总件数（数量求和） */
    int sumQuantityByUserId(Long userId);
    int deleteByIdAndUserId(@Param("id") Long id, @Param("userId") Long userId);
    int deleteByUserIdAndIds(@Param("userId") Long userId, @Param("ids") Collection<Long> ids);
    int delete(Long id);
    int deleteByUserId(Long userId);
}
