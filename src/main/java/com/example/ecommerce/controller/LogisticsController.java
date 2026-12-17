package com.example.ecommerce.controller;

import com.example.ecommerce.common.ApiResponse;
import com.example.ecommerce.common.CurrentUser;
import com.example.ecommerce.dto.OrderLogisticsView;
import com.example.ecommerce.entity.User;
import com.example.ecommerce.service.LogisticsService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import jakarta.servlet.http.HttpSession;

@RestController
@RequestMapping("/api/logistics")
public class LogisticsController {
    private final LogisticsService logisticsService;

    public LogisticsController(LogisticsService logisticsService) {
        this.logisticsService = logisticsService;
    }

    @GetMapping("/{orderId}")
    public ApiResponse<OrderLogisticsView> get(@PathVariable Long orderId, HttpSession session) {
        User user = CurrentUser.get(session);
        boolean admin = user.getRole() != null && user.getRole() == 1;
        return ApiResponse.success(logisticsService.get(user.getId(), orderId, admin));
    }
}
