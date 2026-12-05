package com.example.ecommerce.service;

import com.example.ecommerce.dto.CreateOrderRequest;
import com.example.ecommerce.dto.OrderCreateView;
import com.example.ecommerce.dto.OrderDetailView;

import java.util.List;

public interface OrderService {
    OrderDetailView getForUser(Long userId, Long orderId, boolean admin);
    List<OrderDetailView> listForUser(Long userId, boolean admin);
    OrderCreateView createFromCart(Long userId, CreateOrderRequest request);
    OrderDetailView changeStatus(Long userId, boolean admin, Long orderId, String action);
}
