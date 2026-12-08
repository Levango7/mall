package com.example.ecommerce.service;

import com.example.ecommerce.dto.CartItemView;
import com.example.ecommerce.dto.CheckoutView;

import java.util.List;

public interface CartService {
    List<CartItemView> findByUserId(Long userId);
    void addToCart(Long userId, Long productId, Integer quantity);
    /** 多规格商品按 SKU 加入购物车；单规格商品 skuId 传 null */
    void addToCart(Long userId, Long productId, Long skuId, Integer quantity);
    void updateQuantity(Long userId, Long cartId, Integer quantity);
    /** 切换购物车项规格；目标规格已在购物车中时合并数量 */
    void switchSku(Long userId, Long cartId, Long skuId);
    void delete(Long userId, Long cartId);
    /** 批量删除，返回实际删除数量 */
    int deleteBatch(Long userId, List<Long> cartIds);
    /** 清理失效购物车项（商品下架/不存在、规格下架、库存不足），返回清理数量 */
    int removeInvalid(Long userId);
    /** 购物车商品总件数 */
    int countTotalQuantity(Long userId);
    void clearByUserId(Long userId);
    CheckoutView checkout(Long userId, List<Long> cartIds);
    List<CartItemView> getCheckoutItems(Long userId, List<Long> cartIds);
    void deletePurchasedItems(Long userId, List<Long> cartIds);
}
