package com.example.ecommerce.controller;

import com.example.ecommerce.common.ApiResponse;
import com.example.ecommerce.common.CurrentUser;
import com.example.ecommerce.dto.ProductReviewListView;
import com.example.ecommerce.dto.ProductReviewRequest;
import com.example.ecommerce.dto.ProductReviewView;
import com.example.ecommerce.entity.User;
import com.example.ecommerce.service.ProductReviewService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;

@RestController
@RequestMapping("/api/review")
public class ReviewController {
    private final ProductReviewService productReviewService;

    public ReviewController(ProductReviewService productReviewService) {
        this.productReviewService = productReviewService;
    }

    /** 商品评价公开分页列表，包含平均分与评价总数 */
    @GetMapping("/product/{productId}")
    public ApiResponse<ProductReviewListView> list(@PathVariable Long productId,
                                                   @RequestParam(defaultValue = "1") int page,
                                                   @RequestParam(defaultValue = "5") int size) {
        return ApiResponse.success(productReviewService.listByProduct(productId, page, size));
    }

    /** 买家对已完成订单明细提交评价，每条明细仅可评价一次 */
    @PostMapping
    public ApiResponse<ProductReviewView> create(@Valid @RequestBody ProductReviewRequest request,
                                                 HttpSession session) {
        User user = CurrentUser.get(session);
        return ApiResponse.success(productReviewService.create(
                user.getId(), user.getUsername(), request));
    }
}
