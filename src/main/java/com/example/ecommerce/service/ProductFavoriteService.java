package com.example.ecommerce.service;

import com.example.ecommerce.dto.FavoriteView;
import com.example.ecommerce.dto.PageView;

public interface ProductFavoriteService {
    PageView<FavoriteView> page(Long userId, int page, int size);

    void add(Long userId, Long productId);

    void remove(Long userId, Long productId);

    boolean isFavorite(Long userId, Long productId);
}
