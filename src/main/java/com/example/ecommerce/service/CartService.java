package com.example.ecommerce.service;

import com.example.ecommerce.dto.CartItemView;
import com.example.ecommerce.dto.CheckoutView;

import java.util.List;

public interface CartService {
    List<CartItemView> findByUserId(Long userId);
    void addToCart(Long userId, Long productId, Integer quantity);
    void updateQuantity(Long userId, Long cartId, Integer quantity);
    void delete(Long userId, Long cartId);
    void clearByUserId(Long userId);
    CheckoutView checkout(Long userId, List<Long> cartIds);
    List<CartItemView> getCheckoutItems(Long userId, List<Long> cartIds);
    void deletePurchasedItems(Long userId, List<Long> cartIds);
}
