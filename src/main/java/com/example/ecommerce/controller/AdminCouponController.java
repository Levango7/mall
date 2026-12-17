package com.example.ecommerce.controller;

import com.example.ecommerce.common.ApiResponse;
import com.example.ecommerce.common.CurrentUser;
import com.example.ecommerce.dto.CouponTemplateCreateRequest;
import com.example.ecommerce.dto.CouponTemplateView;
import com.example.ecommerce.entity.User;
import com.example.ecommerce.service.CouponService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;
import java.util.List;

/** 管理端优惠券模板：查询、创建、启停。 */
@RestController
@RequestMapping("/api/admin/coupon")
public class AdminCouponController {
    private final CouponService couponService;

    public AdminCouponController(CouponService couponService) {
        this.couponService = couponService;
    }

    @GetMapping("/templates")
    public ApiResponse<List<CouponTemplateView>> listTemplates(
            @RequestParam(required = false) Integer status,
            HttpSession session) {
        requireAdmin(session);
        return ApiResponse.success(couponService.listTemplates(status));
    }

    @PostMapping("/templates")
    public ApiResponse<CouponTemplateView> createTemplate(
            @Valid @RequestBody CouponTemplateCreateRequest request,
            HttpSession session) {
        requireAdmin(session);
        return ApiResponse.success(couponService.createTemplate(request));
    }

    @PutMapping("/templates/{id}/status")
    public ApiResponse<CouponTemplateView> updateStatus(@PathVariable Long id,
                                                        @RequestParam Integer status,
                                                        HttpSession session) {
        requireAdmin(session);
        return ApiResponse.success(couponService.updateTemplateStatus(id, status));
    }

    private void requireAdmin(HttpSession session) {
        User user = CurrentUser.get(session);
        CurrentUser.requireAdmin(user);
    }
}
