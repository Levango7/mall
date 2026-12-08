package com.example.ecommerce.service.impl;

import com.example.ecommerce.common.BusinessException;
import com.example.ecommerce.dto.FavoriteView;
import com.example.ecommerce.dto.PageView;
import com.example.ecommerce.entity.Product;
import com.example.ecommerce.mapper.ProductFavoriteMapper;
import com.example.ecommerce.mapper.ProductMapper;
import com.example.ecommerce.service.ProductFavoriteService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
public class ProductFavoriteServiceImpl implements ProductFavoriteService {
    private static final int MAX_PAGE_SIZE = 50;

    private final ProductFavoriteMapper favoriteMapper;
    private final ProductMapper productMapper;

    public ProductFavoriteServiceImpl(ProductFavoriteMapper favoriteMapper,
                                      ProductMapper productMapper) {
        this.favoriteMapper = favoriteMapper;
        this.productMapper = productMapper;
    }

    @Override
    public PageView<FavoriteView> page(Long userId, int page, int size) {
        if (page < 1) {
            throw BusinessException.badRequest("页码必须大于 0");
        }
        if (size < 1 || size > MAX_PAGE_SIZE) {
            throw BusinessException.badRequest("每页数量应在 1-" + MAX_PAGE_SIZE + " 之间");
        }
        long total = favoriteMapper.countByUserId(userId);
        List<FavoriteView> items = total == 0
                ? java.util.Collections.emptyList()
                : favoriteMapper.findPageByUserId(userId, (page - 1) * size, size);
        return new PageView<>(items, page, size, total);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void add(Long userId, Long productId) {
        Product product = requireProduct(productId);
        if (product.getStatus() == null || product.getStatus() != 1) {
            throw BusinessException.conflict("PRODUCT_UNAVAILABLE", "商品已下架，暂不可收藏");
        }
        favoriteMapper.insertIfAbsent(userId, productId);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void remove(Long userId, Long productId) {
        if (productId == null || productId <= 0) {
            throw BusinessException.badRequest("商品 ID 不正确");
        }
        favoriteMapper.delete(userId, productId);
    }

    @Override
    public boolean isFavorite(Long userId, Long productId) {
        if (productId == null || productId <= 0) {
            return false;
        }
        return favoriteMapper.countByUserAndProduct(userId, productId) > 0;
    }

    private Product requireProduct(Long productId) {
        if (productId == null || productId <= 0) {
            throw BusinessException.badRequest("商品 ID 不正确");
        }
        Product product = productMapper.findById(productId);
        if (product == null) {
            throw BusinessException.notFound("商品不存在");
        }
        return product;
    }
}
