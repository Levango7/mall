package com.example.ecommerce.controller;

import com.example.ecommerce.common.ApiResponse;
import com.example.ecommerce.common.CurrentUser;
import com.example.ecommerce.dto.AdminReviewView;
import com.example.ecommerce.dto.PageView;
import com.example.ecommerce.dto.ReviewReplyRequest;
import com.example.ecommerce.entity.User;
import com.example.ecommerce.service.ProductReviewService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;

/** 管理端商品评价：分页筛选、展示状态控制与商家回复。 */
@RestController
@RequestMapping("/api/admin/review")
public class AdminReviewController {
    private final ProductReviewService productReviewService;

    public AdminReviewController(ProductReviewService productReviewService) {
        this.productReviewService = productReviewService;
    }

    @GetMapping("/page")
    public ApiResponse<PageView<AdminReviewView>> page(
            @RequestParam(required = false) Long productId,
            @RequestParam(required = false) Integer status,
            @RequestParam(required = false) String keyword,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "10") int size,
            HttpSession session) {
        requireAdmin(session);
        return ApiResponse.success(productReviewService.listAdmin(
                productId, status, keyword, page, size));
    }

    @PutMapping("/{id}/status")
    public ApiResponse<AdminReviewView> updateStatus(@PathVariable Long id,
                                                     @RequestParam Integer status,
                                                     HttpSession session) {
        requireAdmin(session);
        return ApiResponse.success(productReviewService.updateStatus(id, status));
    }

    @PutMapping("/{id}/reply")
    public ApiResponse<AdminReviewView> updateReply(@PathVariable Long id,
                                                    @Valid @RequestBody ReviewReplyRequest request,
                                                    HttpSession session) {
        requireAdmin(session);
        return ApiResponse.success(productReviewService.updateReply(
                id, request == null ? null : request.getReplyContent()));
    }

    private void requireAdmin(HttpSession session) {
        User user = CurrentUser.get(session);
        CurrentUser.requireAdmin(user);
    }
}
