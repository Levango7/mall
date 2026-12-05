package com.example.ecommerce.controller;

import com.example.ecommerce.common.ApiResponse;
import com.example.ecommerce.common.CurrentUser;
import com.example.ecommerce.dto.CreateOrderRequest;
import com.example.ecommerce.dto.OrderCreateView;
import com.example.ecommerce.dto.OrderDetailView;
import com.example.ecommerce.entity.User;
import com.example.ecommerce.service.OrderService;
import org.springframework.web.bind.annotation.*;

import javax.servlet.http.HttpSession;
import javax.validation.Valid;
import java.util.List;

@RestController
@RequestMapping("/api/order")
public class OrderController {
    private final OrderService orderService;

    public OrderController(OrderService orderService) {
        this.orderService = orderService;
    }

    @GetMapping("/list")
    public ApiResponse<List<OrderDetailView>> getOrderList(HttpSession session) {
        User user = CurrentUser.get(session);
        return ApiResponse.success(orderService.listForUser(user.getId(), isAdmin(user)));
    }

    @GetMapping("/detail/{id}")
    public ApiResponse<OrderDetailView> getOrderDetail(@PathVariable Long id, HttpSession session) {
        User user = CurrentUser.get(session);
        return ApiResponse.success(orderService.getForUser(user.getId(), id, isAdmin(user)));
    }

    @PostMapping("/create")
    public ApiResponse<OrderCreateView> createOrder(@Valid @RequestBody CreateOrderRequest request,
                                                    HttpSession session) {
        User user = CurrentUser.get(session);
        return ApiResponse.success(orderService.createFromCart(user.getId(), request));
    }

    @PutMapping("/{id}/status")
    public ApiResponse<OrderDetailView> updateStatus(@PathVariable Long id, @RequestParam String action,
                                                      HttpSession session) {
        User user = CurrentUser.get(session);
        return ApiResponse.success(orderService.changeStatus(user.getId(), isAdmin(user), id, action));
    }

    private boolean isAdmin(User user) {
        return user.getRole() != null && user.getRole() == 1;
    }
}
