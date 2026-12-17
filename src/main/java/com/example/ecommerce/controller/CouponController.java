package com.example.ecommerce.controller;

import com.example.ecommerce.common.ApiResponse;
import com.example.ecommerce.common.CurrentUser;
import com.example.ecommerce.dto.CouponClaimView;
import com.example.ecommerce.dto.CouponTemplateView;
import com.example.ecommerce.dto.CouponTrialRequest;
import com.example.ecommerce.dto.CouponTrialView;
import com.example.ecommerce.dto.UserCouponView;
import com.example.ecommerce.entity.User;
import com.example.ecommerce.service.CouponService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;
import java.util.List;

@RestController
@RequestMapping("/api/coupon")
public class CouponController {
    private final CouponService couponService;

    public CouponController(CouponService couponService) {
        this.couponService = couponService;
    }

    @GetMapping("/available")
    public ApiResponse<List<CouponTemplateView>> available(HttpSession session) {
        User user = CurrentUser.get(session);
        return ApiResponse.success(couponService.listAvailableTemplates(user.getId()));
    }

    @GetMapping("/list")
    public ApiResponse<List<UserCouponView>> list(@RequestParam(required = false) Integer status,
                                                  HttpSession session) {
        User user = CurrentUser.get(session);
        return ApiResponse.success(couponService.listMine(user.getId(), status));
    }

    @PostMapping("/claim")
    public ApiResponse<CouponClaimView> claim(@RequestParam Long templateId, HttpSession session) {
        User user = CurrentUser.get(session);
        return ApiResponse.success(couponService.claim(user.getId(), templateId));
    }

    @PostMapping("/trial")
    public ApiResponse<CouponTrialView> trial(@Valid @RequestBody CouponTrialRequest request,
                                              HttpSession session) {
        User user = CurrentUser.get(session);
        return ApiResponse.success(couponService.trial(user.getId(), request));
    }
}
