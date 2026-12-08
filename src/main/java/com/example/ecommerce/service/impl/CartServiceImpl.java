package com.example.ecommerce.service.impl;

import com.example.ecommerce.common.BusinessException;
import com.example.ecommerce.dto.CartItemView;
import com.example.ecommerce.dto.CheckoutView;
import com.example.ecommerce.entity.Cart;
import com.example.ecommerce.entity.Product;
import com.example.ecommerce.entity.ProductSku;
import com.example.ecommerce.mapper.CartMapper;
import com.example.ecommerce.mapper.ProductMapper;
import com.example.ecommerce.mapper.ProductSkuMapper;
import com.example.ecommerce.service.CartService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

@Service
public class CartServiceImpl implements CartService {
    private final CartMapper cartMapper;
    private final ProductMapper productMapper;
    private final ProductSkuMapper productSkuMapper;

    public CartServiceImpl(CartMapper cartMapper, ProductMapper productMapper,
                           ProductSkuMapper productSkuMapper) {
        this.cartMapper = cartMapper;
        this.productMapper = productMapper;
        this.productSkuMapper = productSkuMapper;
    }

    @Override
    public List<CartItemView> findByUserId(Long userId) {
        return toViews(cartMapper.findByUserId(userId));
    }

    @Override
    @Transactional
    public void addToCart(Long userId, Long productId, Integer quantity) {
        addToCart(userId, productId, null, quantity);
    }

    @Override
    @Transactional
    public void addToCart(Long userId, Long productId, Long skuId, Integer quantity) {
        validateQuantity(quantity);
        Product product = productMapper.findById(productId);
        if (product == null || product.getStatus() == null || product.getStatus() != 1) {
            throw BusinessException.conflict("PRODUCT_UNAVAILABLE", "商品不存在或已下架");
        }
        boolean hasSku = Boolean.TRUE.equals(product.getHasSku());
        if (hasSku && skuId == null) {
            throw BusinessException.badRequest("请选择商品规格");
        }
        if (!hasSku && skuId != null) {
            throw BusinessException.badRequest("该商品不支持规格选择");
        }
        if (skuId != null) {
            addSkuToCart(userId, productId, skuId, quantity);
            return;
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

    private void addSkuToCart(Long userId, Long productId, Long skuId, Integer quantity) {
        ProductSku sku = productSkuMapper.findById(skuId);
        if (sku == null || !productId.equals(sku.getProductId())) {
            throw BusinessException.notFound("商品规格不存在");
        }
        if (sku.getStatus() == null || sku.getStatus() != 1) {
            throw BusinessException.conflict("SKU_UNAVAILABLE", "商品规格已下架");
        }
        Cart existing = cartMapper.findByUserIdAndSkuId(userId, skuId);
        int currentQuantity = existing == null ? 0 : existing.getQuantity();
        if (currentQuantity + quantity > 100) {
            throw BusinessException.conflict("CART_QUANTITY_LIMIT", "同一商品购物车数量不能超过 100");
        }
        if (sku.getStock() == null || sku.getStock() < currentQuantity + quantity) {
            throw BusinessException.conflict("INSUFFICIENT_STOCK", "商品规格库存不足");
        }
        if (existing == null) {
            Cart cart = new Cart();
            cart.setUserId(userId);
            cart.setProductId(productId);
            cart.setSkuId(skuId);
            cart.setQuantity(quantity);
            cartMapper.insert(cart);
        } else if (cartMapper.increaseQuantityBySku(userId, skuId, quantity) != 1) {
            throw BusinessException.conflict("CART_UPDATE_CONFLICT", "购物车数量更新失败，请刷新后重试");
        }
    }

    @Override
    @Transactional
    public void updateQuantity(Long userId, Long cartId, Integer quantity) {
        validateQuantity(quantity);
        Cart cart = requireOwnedCart(userId, cartId);
        if (cart.getSkuId() != null) {
            ProductSku sku = productSkuMapper.findById(cart.getSkuId());
            if (sku == null || sku.getStatus() == null || sku.getStatus() != 1
                    || sku.getStock() == null || sku.getStock() < quantity) {
                throw BusinessException.conflict("INSUFFICIENT_STOCK", "商品规格库存不足");
            }
        } else {
            Product product = productMapper.findById(cart.getProductId());
            if (product == null || product.getStock() == null || product.getStock() < quantity) {
                throw BusinessException.conflict("INSUFFICIENT_STOCK", "商品库存不足");
            }
        }
        if (cartMapper.updateByIdAndUserId(cartId, userId, quantity) != 1) {
            throw BusinessException.notFound("购物车项不存在或无权操作");
        }
    }

    @Override
    @Transactional
    public void switchSku(Long userId, Long cartId, Long skuId) {
        if (skuId == null) {
            throw BusinessException.badRequest("请选择目标规格");
        }
        Cart cart = requireOwnedCart(userId, cartId);
        if (cart.getSkuId() == null) {
            throw BusinessException.badRequest("该购物车项不支持规格切换");
        }
        if (cart.getSkuId().equals(skuId)) {
            return;
        }
        ProductSku target = productSkuMapper.findById(skuId);
        if (target == null || !cart.getProductId().equals(target.getProductId())) {
            throw BusinessException.notFound("目标规格不存在");
        }
        if (target.getStatus() == null || target.getStatus() != 1) {
            throw BusinessException.conflict("SKU_UNAVAILABLE", "目标规格已下架");
        }
        Cart existing = cartMapper.findByUserIdAndSkuId(userId, skuId);
        int mergedQuantity = cart.getQuantity() + (existing == null ? 0 : existing.getQuantity());
        if (mergedQuantity > 100) {
            throw BusinessException.conflict("CART_QUANTITY_LIMIT", "合并后数量不能超过 100");
        }
        if (target.getStock() == null || target.getStock() < mergedQuantity) {
            throw BusinessException.conflict("INSUFFICIENT_STOCK", "目标规格库存不足");
        }
        if (existing != null) {
            // 目标规格已在购物车中：合并数量后删除当前项
            if (cartMapper.increaseQuantityBySku(userId, skuId, cart.getQuantity()) != 1) {
                throw BusinessException.conflict("CART_CHANGED", "购物车已变化，请刷新后重试");
            }
            if (cartMapper.deleteByIdAndUserId(cartId, userId) != 1) {
                throw BusinessException.conflict("CART_CHANGED", "购物车已变化，请刷新后重试");
            }
        } else if (cartMapper.updateSku(cartId, userId, skuId) != 1) {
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
    public int deleteBatch(Long userId, List<Long> cartIds) {
        if (cartIds == null || cartIds.isEmpty()) {
            throw BusinessException.badRequest("请选择要删除的购物车项");
        }
        if (cartIds.contains(null)) {
            throw BusinessException.badRequest("购物车项 ID 不能为空");
        }
        Set<Long> ids = new HashSet<>(cartIds);
        if (ids.size() > 100) {
            throw BusinessException.badRequest("单次最多删除 100 项");
        }
        return cartMapper.deleteByUserIdAndIds(userId, ids);
    }

    @Override
    @Transactional
    public int removeInvalid(Long userId) {
        List<Long> invalidIds = findByUserId(userId).stream()
                .filter(item -> !item.isAvailable())
                .map(CartItemView::getId)
                .collect(Collectors.toList());
        if (invalidIds.isEmpty()) {
            return 0;
        }
        return cartMapper.deleteByUserIdAndIds(userId, new HashSet<>(invalidIds));
    }

    @Override
    public int countTotalQuantity(Long userId) {
        return cartMapper.sumQuantityByUserId(userId);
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
        List<Long> skuIds = carts.stream().map(Cart::getSkuId).filter(Objects::nonNull)
                .distinct().collect(Collectors.toList());
        Map<Long, ProductSku> skus = new HashMap<>();
        if (!skuIds.isEmpty()) {
            for (ProductSku sku : productSkuMapper.findByIds(skuIds)) {
                skus.put(sku.getId(), sku);
            }
        }
        List<CartItemView> views = new ArrayList<>();
        for (Cart cart : carts) {
            Product product = products.get(cart.getProductId());
            ProductSku sku = cart.getSkuId() == null ? null : skus.get(cart.getSkuId());
            CartItemView view = new CartItemView();
            view.setId(cart.getId());
            view.setUserId(cart.getUserId());
            view.setProductId(cart.getProductId());
            view.setSkuId(cart.getSkuId());
            view.setQuantity(cart.getQuantity());
            if (sku != null) {
                view.setSkuCode(sku.getSkuCode());
                view.setSkuSpec(sku.getSpecText());
                view.setSkuImage(sku.getImage());
            }
            if (product != null) {
                view.setProductName(product.getName());
                applyPriceAndStock(view, product, sku, cart.getQuantity());
            }
            String reason = unavailableReason(product, sku, cart.getQuantity());
            view.setAvailable(reason == null);
            view.setUnavailableReason(reason);
            views.add(view);
        }
        return views;
    }

    private void applyPriceAndStock(CartItemView view, Product product, ProductSku sku, int quantity) {
        if (sku != null) {
            view.setPrice(sku.getPrice());
            view.setStock(sku.getStock());
            view.setImage(sku.getImage() == null || sku.getImage().trim().isEmpty()
                    ? product.getImage() : sku.getImage());
            if (sku.getPrice() != null) {
                view.setSubtotal(sku.getPrice().multiply(BigDecimal.valueOf(quantity)));
            }
            return;
        }
        view.setPrice(product.getPrice());
        view.setStock(product.getStock());
        view.setImage(product.getImage());
        if (product.getPrice() != null) {
            view.setSubtotal(product.getPrice().multiply(BigDecimal.valueOf(quantity)));
        }
    }

    private String unavailableReason(Product product, ProductSku sku, int quantity) {
        if (product == null) {
            return "商品不存在";
        }
        if (product.getStatus() == null || product.getStatus() != 1) {
            return "商品已下架";
        }
        if (sku == null) {
            if (product.getStock() == null || product.getStock() < quantity) {
                return "库存不足";
            }
            return null;
        }
        if (sku.getStatus() == null || sku.getStatus() != 1) {
            return "商品规格已下架";
        }
        if (sku.getStock() == null || sku.getStock() < quantity) {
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
