package com.example.ecommerce.controller;

import com.example.ecommerce.common.ApiResponse;
import com.example.ecommerce.common.CurrentUser;
import com.example.ecommerce.dto.AdminDashboardView;
import com.example.ecommerce.service.AdminDashboardService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import jakarta.servlet.http.HttpSession;

/** 管理端经营概览：仅管理员可查看运营汇总与待办。 */
@RestController
@RequestMapping("/api/admin/dashboard")
public class AdminDashboardController {
    private final AdminDashboardService adminDashboardService;

    public AdminDashboardController(AdminDashboardService adminDashboardService) {
        this.adminDashboardService = adminDashboardService;
    }

    @GetMapping
    public ApiResponse<AdminDashboardView> overview(HttpSession session) {
        CurrentUser.requireAdmin(CurrentUser.get(session));
        return ApiResponse.success(adminDashboardService.getOverview());
    }
}
