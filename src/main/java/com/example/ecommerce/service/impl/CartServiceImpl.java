package com.example.ecommerce.service.impl;

import com.example.ecommerce.common.BusinessException;
import com.example.ecommerce.dto.CartItemView;
import com.example.ecommerce.dto.CheckoutView;
import com.example.ecommerce.entity.Cart;
import com.example.ecommerce.entity.Product;
import com.example.ecommerce.mapper.CartMapper;
import com.example.ecommerce.mapper.ProductMapper;
import com.example.ecommerce.service.CartService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

@Service
public class CartServiceImpl implements CartService {
    private final CartMapper cartMapper;
    private final ProductMapper productMapper;

    public CartServiceImpl(CartMapper cartMapper, ProductMapper productMapper) {
        this.cartMapper = cartMapper;
        this.productMapper = productMapper;
    }

    @Override
    public List<CartItemView> findByUserId(Long userId) {
        return toViews(cartMapper.findByUserId(userId));
    }

    @Override
    @Transactional
    public void addToCart(Long userId, Long productId, Integer quantity) {
        validateQuantity(quantity);
        Product product = productMapper.findById(productId);
        if (product == null || product.getStatus() == null || product.getStatus() != 1) {
            throw BusinessException.conflict("PRODUCT_UNAVAILABLE", "商品不存在或已下架");
        }
        Cart existing = cartMapper.findByUserIdAndProductId(userId, productId);
        int currentQuantity = existing == null ? 0 : existing.getQuantity();
        if (currentQuantity + quantity > 100) {
            throw BusinessException.conflict("CART_QUANTITY_LIMIT", "同一商品购物车数量不能超过 100");
        }
        if (product.getStock() == null || product.getStock() < currentQuantity + quantity) {
            throw BusinessException.conflict("INSUFFICIENT_STOCK", "商品库存不足");
        }
        if (existing == null) {
            Cart cart = new Cart();
            cart.setUserId(userId);
            cart.setProductId(productId);
            cart.setQuantity(quantity);
            cartMapper.insert(cart);
        } else if (cartMapper.increaseQuantity(userId, productId, quantity) != 1) {
            throw BusinessException.conflict("CART_UPDATE_CONFLICT", "购物车数量更新失败，请刷新后重试");
        }
    }

    @Override
    @Transactional
    public void updateQuantity(Long userId, Long cartId, Integer quantity) {
        validateQuantity(quantity);
        Cart cart = requireOwnedCart(userId, cartId);
        Product product = productMapper.findById(cart.getProductId());
        if (product == null || product.getStock() == null || product.getStock() < quantity) {
            throw BusinessException.conflict("INSUFFICIENT_STOCK", "商品库存不足");
        }
        if (cartMapper.updateByIdAndUserId(cartId, userId, quantity) != 1) {
            throw BusinessException.notFound("购物车项不存在或无权操作");
        }
    }

    @Override
    @Transactional
    public void delete(Long userId, Long cartId) {
        if (cartMapper.deleteByIdAndUserId(cartId, userId) != 1) {
            throw BusinessException.notFound("购物车项不存在或无权操作");
        }
    }

    @Override
    @Transactional
    public void clearByUserId(Long userId) {
        cartMapper.deleteByUserId(userId);
    }

    @Override
    public CheckoutView checkout(Long userId, List<Long> cartIds) {
        List<CartItemView> items = getCheckoutItems(userId, cartIds);
        BigDecimal total = items.stream()
                .map(CartItemView::getSubtotal)
                .filter(value -> value != null)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        boolean allAvailable = items.stream().allMatch(CartItemView::isAvailable);
        return new CheckoutView(items, total, allAvailable);
    }

    @Override
    public List<CartItemView> getCheckoutItems(Long userId, List<Long> cartIds) {
        if (cartIds == null || cartIds.isEmpty()) {
            throw BusinessException.badRequest("请选择要结算的购物车项");
        }
        Set<Long> distinctIds = new HashSet<>(cartIds);
        if (distinctIds.size() > 100) {
            throw BusinessException.badRequest("单次结算不能超过 100 项");
        }
        List<Cart> carts = cartMapper.findByUserIdAndIds(userId, distinctIds);
        if (carts.size() != distinctIds.size()) {
            throw BusinessException.notFound("部分购物车项不存在或无权访问");
        }
        return toViews(carts);
    }

    @Override
    public void deletePurchasedItems(Long userId, List<Long> cartIds) {
        Set<Long> ids = new HashSet<>(cartIds);
        if (cartMapper.deleteByUserIdAndIds(userId, ids) != ids.size()) {
            throw BusinessException.conflict("CART_CHANGED", "购物车已变化，请刷新后重试");
        }
    }

    private Cart requireOwnedCart(Long userId, Long cartId) {
        Cart cart = cartMapper.findByIdAndUserId(cartId, userId);
        if (cart == null) {
            throw BusinessException.notFound("购物车项不存在或无权操作");
        }
        return cart;
    }

    private List<CartItemView> toViews(List<Cart> carts) {
        if (carts == null || carts.isEmpty()) {
            return Collections.emptyList();
        }
        List<Long> productIds = carts.stream().map(Cart::getProductId).distinct().collect(Collectors.toList());
        Map<Long, Product> products = new LinkedHashMap<>();
        for (Product product : productMapper.findByIds(productIds)) {
            products.put(product.getId(), product);
        }
        List<CartItemView> views = new ArrayList<>();
        for (Cart cart : carts) {
            Product product = products.get(cart.getProductId());
            CartItemView view = new CartItemView();
            view.setId(cart.getId());
            view.setUserId(cart.getUserId());
            view.setProductId(cart.getProductId());
            view.setQuantity(cart.getQuantity());
            if (product != null) {
                view.setProductName(product.getName());
                view.setPrice(product.getPrice());
                view.setImage(product.getImage());
                view.setStock(product.getStock());
                view.setStatus(product.getStatus());
                view.setSubtotal(product.getPrice().multiply(BigDecimal.valueOf(cart.getQuantity())));
            }
            String reason = unavailableReason(product, cart.getQuantity());
            view.setAvailable(reason == null);
            view.setUnavailableReason(reason);
            views.add(view);
        }
        return views;
    }

    private String unavailableReason(Product product, int quantity) {
        if (product == null) {
            return "商品不存在";
        }
        if (product.getStatus() == null || product.getStatus() != 1) {
            return "商品已下架";
        }
        if (product.getStock() == null || product.getStock() < quantity) {
            return "库存不足";
        }
        return null;
    }

    private void validateQuantity(Integer quantity) {
        if (quantity == null || quantity < 1 || quantity > 100) {
            throw BusinessException.badRequest("商品数量必须为 1-100");
        }
    }
}
