package com.example.ecommerce.service;

import com.example.ecommerce.dto.ProductReviewListView;
import com.example.ecommerce.dto.ProductReviewRequest;
import com.example.ecommerce.dto.ProductReviewView;

public interface ProductReviewService {
    ProductReviewListView listByProduct(Long productId, int page, int size);

    ProductReviewView create(Long userId, String username, ProductReviewRequest request);
}
