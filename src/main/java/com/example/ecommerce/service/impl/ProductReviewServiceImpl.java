package com.example.ecommerce.service.impl;

import com.example.ecommerce.common.BusinessException;
import com.example.ecommerce.dto.AdminReviewView;
import com.example.ecommerce.dto.OrderStatus;
import com.example.ecommerce.dto.PageView;
import com.example.ecommerce.dto.ProductReviewListView;
import com.example.ecommerce.dto.ProductReviewRequest;
import com.example.ecommerce.dto.ProductReviewView;
import com.example.ecommerce.entity.Order;
import com.example.ecommerce.entity.OrderItem;
import com.example.ecommerce.entity.ProductReview;
import com.example.ecommerce.mapper.OrderItemMapper;
import com.example.ecommerce.mapper.OrderMapper;
import com.example.ecommerce.mapper.ProductMapper;
import com.example.ecommerce.mapper.ProductReviewMapper;
import com.example.ecommerce.service.ProductReviewService;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.Collections;
import java.util.Date;
import java.util.List;

@Service
public class ProductReviewServiceImpl implements ProductReviewService {
    private static final int MAX_PAGE_SIZE = 50;
    private static final int MAX_CONTENT_LENGTH = 500;
    private static final int MAX_REPLY_LENGTH = 300;
    private static final int STATUS_VISIBLE = 1;

    private final ProductReviewMapper reviewMapper;
    private final ProductMapper productMapper;
    private final OrderMapper orderMapper;
    private final OrderItemMapper orderItemMapper;

    public ProductReviewServiceImpl(ProductReviewMapper reviewMapper,
                                    ProductMapper productMapper,
                                    OrderMapper orderMapper,
                                    OrderItemMapper orderItemMapper) {
        this.reviewMapper = reviewMapper;
        this.productMapper = productMapper;
        this.orderMapper = orderMapper;
        this.orderItemMapper = orderItemMapper;
    }

    @Override
    public ProductReviewListView listByProduct(Long productId, int page, int size) {
        requireProduct(productId);
        if (page < 1) {
            throw BusinessException.badRequest("页码必须大于 0");
        }
        if (size < 1 || size > MAX_PAGE_SIZE) {
            throw BusinessException.badRequest("每页数量应在 1-" + MAX_PAGE_SIZE + " 之间");
        }
        long total = reviewMapper.countByProductId(productId);
        BigDecimal average = reviewMapper.averageRatingByProductId(productId);
        List<ProductReviewView> items = total == 0
                ? Collections.emptyList()
                : reviewMapper.findPageByProductId(productId, (page - 1) * size, size);
        return new ProductReviewListView(items, page, size, total, average);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public ProductReviewView create(Long userId, String username, ProductReviewRequest request) {
        if (request == null || request.getOrderItemId() == null) {
            throw BusinessException.badRequest("订单明细不能为空");
        }
        int rating = requireRating(request.getRating());
        String content = requireContent(request.getContent());

        OrderItem item = orderItemMapper.findById(request.getOrderItemId());
        if (item == null) {
            throw BusinessException.notFound("订单明细不存在或无权评价");
        }
        Order order = orderMapper.findById(item.getOrderId());
        if (order == null || order.getUserId() == null || !order.getUserId().equals(userId)) {
            throw BusinessException.notFound("订单明细不存在或无权评价");
        }
        if (order.getStatus() == null || order.getStatus() != OrderStatus.COMPLETED) {
            throw BusinessException.conflict("ORDER_NOT_COMPLETED", "仅已完成订单可以评价");
        }
        int quantity = item.getQuantity() == null ? 0 : item.getQuantity();
        int refunded = item.getRefundedQuantity() == null ? 0 : item.getRefundedQuantity();
        if (quantity > 0 && refunded >= quantity) {
            throw BusinessException.conflict("REVIEW_NOT_ALLOWED", "该商品已全额退款，无法评价");
        }
        if (reviewMapper.findByOrderItemIdAndUserId(item.getId(), userId) != null) {
            throw BusinessException.conflict("REVIEW_EXISTS", "该商品已评价");
        }

        boolean anonymous = Boolean.TRUE.equals(request.getAnonymous());
        ProductReview review = new ProductReview();
        review.setUserId(userId);
        review.setOrderId(order.getId());
        review.setOrderItemId(item.getId());
        review.setProductId(item.getProductId());
        review.setRating(rating);
        review.setContent(content);
        review.setAnonymous(anonymous);
        review.setStatus(STATUS_VISIBLE);
        try {
            reviewMapper.insert(review);
        } catch (DuplicateKeyException ex) {
            // 并发重复提交由唯一索引兜底
            throw BusinessException.conflict("REVIEW_EXISTS", "该商品已评价");
        }
        ProductReview saved = reviewMapper.findById(review.getId());
        String displayName = anonymous ? "匿名用户" : maskUsername(username);
        return ProductReviewView.from(saved == null ? review : saved, displayName, item.getSkuName());
    }

    private void requireProduct(Long productId) {
        if (productId == null || productId <= 0 || productMapper.findById(productId) == null) {
            throw BusinessException.notFound("商品不存在");
        }
    }

    @Override
    public PageView<AdminReviewView> listAdmin(Long productId, Integer status, String keyword,
                                                int page, int size) {
        if (page < 1) {
            throw BusinessException.badRequest("页码必须大于 0");
        }
        if (size < 1 || size > MAX_PAGE_SIZE) {
            throw BusinessException.badRequest("每页数量应在 1-" + MAX_PAGE_SIZE + " 之间");
        }
        if (productId != null && productId <= 0) {
            throw BusinessException.badRequest("商品 ID 不合法");
        }
        if (status != null && status != 0 && status != 1) {
            throw BusinessException.badRequest("评价状态不合法");
        }
        String normalizedKeyword = keyword == null ? null : keyword.trim();
        if (normalizedKeyword != null && normalizedKeyword.isEmpty()) {
            normalizedKeyword = null;
        }
        if (normalizedKeyword != null && normalizedKeyword.length() > 64) {
            throw BusinessException.badRequest("关键字不能超过 64 个字符");
        }
        long total = reviewMapper.countAdmin(productId, status, normalizedKeyword);
        List<AdminReviewView> items = total == 0
                ? Collections.emptyList()
                : reviewMapper.findAdminPage(productId, status, normalizedKeyword,
                        (page - 1) * size, size);
        return new PageView<>(items, page, size, total);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public AdminReviewView updateStatus(Long id, Integer status) {
        if (id == null || id <= 0) {
            throw BusinessException.badRequest("评价 ID 不合法");
        }
        if (status == null || (status != 0 && status != 1)) {
            throw BusinessException.badRequest("评价状态不合法");
        }
        ProductReview review = reviewMapper.findById(id);
        if (review == null) {
            throw BusinessException.notFound("评价不存在");
        }
        reviewMapper.updateStatus(id, status);
        return reviewMapper.findAdminById(id);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public AdminReviewView updateReply(Long id, String replyContent) {
        if (id == null || id <= 0) {
            throw BusinessException.badRequest("评价 ID 不合法");
        }
        String value = replyContent == null ? "" : replyContent.trim();
        if (value.length() > MAX_REPLY_LENGTH) {
            throw BusinessException.badRequest("商家回复不能超过 " + MAX_REPLY_LENGTH + " 个字符");
        }
        ProductReview review = reviewMapper.findById(id);
        if (review == null) {
            throw BusinessException.notFound("评价不存在");
        }
        if (value.isEmpty()) {
            reviewMapper.updateReply(id, null, null);
        } else {
            reviewMapper.updateReply(id, value, new Date());
        }
        return reviewMapper.findAdminById(id);
    }

    private int requireRating(Integer rating) {
        if (rating == null || rating < 1 || rating > 5) {
            throw BusinessException.badRequest("评分范围是 1-5 星");
        }
        return rating;
    }

    private String requireContent(String content) {
        String value = content == null ? "" : content.trim();
        if (value.isEmpty()) {
            throw BusinessException.badRequest("评价内容不能为空");
        }
        if (value.length() > MAX_CONTENT_LENGTH) {
            throw BusinessException.badRequest("评价内容不能超过 " + MAX_CONTENT_LENGTH + " 个字符");
        }
        return value;
    }

    /** 列表与提交响应统一输出脱敏昵称，避免暴露完整用户名 */
    static String maskUsername(String username) {
        if (username == null || username.trim().isEmpty()) {
            return "用户***";
        }
        String value = username.trim();
        if (value.length() == 1) {
            return value + "***";
        }
        return value.substring(0, 1) + "***";
    }
}
