package com.example.ecommerce.controller;

import com.example.ecommerce.common.ApiResponse;
import com.example.ecommerce.common.CurrentUser;
import com.example.ecommerce.dto.CreateOrderRequest;
import com.example.ecommerce.dto.OrderCreateView;
import com.example.ecommerce.dto.OrderDetailView;
import com.example.ecommerce.dto.PageView;
import com.example.ecommerce.dto.UpdateOrderAddressRequest;
import com.example.ecommerce.entity.User;
import com.example.ecommerce.service.OrderService;
import org.springframework.web.bind.annotation.*;

import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;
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

    @GetMapping("/page")
    public ApiResponse<PageView<OrderDetailView>> getOrderPage(
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "10") int size,
            @RequestParam(required = false) Integer status,
            @RequestParam(required = false) Long userId,
            HttpSession session) {
        User user = CurrentUser.get(session);
        return ApiResponse.success(orderService.pageForUser(user.getId(), isAdmin(user),
                page, size, status, userId));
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
    public ApiResponse<OrderDetailView> updateStatus(@PathVariable Long id,
                                                      @RequestParam String action,
                                                      @RequestParam(required = false) String shippingCompany,
                                                      @RequestParam(required = false) String shippingNo,
                                                      HttpSession session) {
        User user = CurrentUser.get(session);
        return ApiResponse.success(orderService.changeStatus(user.getId(), isAdmin(user), id,
                action, shippingCompany, shippingNo));
    }

    @PutMapping("/{id}/address")
    public ApiResponse<OrderDetailView> updateAddress(@PathVariable Long id,
                                                       @Valid @RequestBody UpdateOrderAddressRequest request,
                                                       HttpSession session) {
        User user = CurrentUser.get(session);
        return ApiResponse.success(orderService.updateAddress(user.getId(), id, request));
    }

    @PostMapping("/{id}/rebuy")
    public ApiResponse<Integer> rebuy(@PathVariable Long id, HttpSession session) {
        User user = CurrentUser.get(session);
        return ApiResponse.success(orderService.rebuy(user.getId(), id));
    }

    @DeleteMapping("/{id}")
    public ApiResponse<Void> deleteOrder(@PathVariable Long id, HttpSession session) {
        User user = CurrentUser.get(session);
        orderService.deleteForUser(user.getId(), id);
        return ApiResponse.success();
    }

    private boolean isAdmin(User user) {
        return user.getRole() != null && user.getRole() == 1;
    }
}
