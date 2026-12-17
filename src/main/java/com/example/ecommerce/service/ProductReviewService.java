package com.example.ecommerce.service;

import com.example.ecommerce.dto.AdminReviewView;
import com.example.ecommerce.dto.PageView;
import com.example.ecommerce.dto.ProductReviewListView;
import com.example.ecommerce.dto.ProductReviewRequest;
import com.example.ecommerce.dto.ProductReviewView;

public interface ProductReviewService {
    ProductReviewListView listByProduct(Long productId, int page, int size);

    ProductReviewView create(Long userId, String username, ProductReviewRequest request);

    /** 管理端分页查询评价：可按商品、展示状态与关键字筛选 */
    PageView<AdminReviewView> listAdmin(Long productId, Integer status, String keyword, int page, int size);

    /** 管理端隐藏或恢复展示评价：0 隐藏，1 展示 */
    AdminReviewView updateStatus(Long id, Integer status);

    /** 管理端回复或清除商家回复；空内容表示清除回复 */
    AdminReviewView updateReply(Long id, String replyContent);
}
