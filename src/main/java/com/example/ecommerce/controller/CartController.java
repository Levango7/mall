package com.example.ecommerce.controller;

import com.example.ecommerce.common.ApiResponse;
import com.example.ecommerce.common.CurrentUser;
import com.example.ecommerce.dto.CartItemView;
import com.example.ecommerce.dto.CheckoutView;
import com.example.ecommerce.entity.User;
import com.example.ecommerce.service.CartService;
import org.springframework.web.bind.annotation.*;

import jakarta.servlet.http.HttpSession;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.stream.Collectors;

@RestController
@RequestMapping("/api/cart")
public class CartController {
    private final CartService cartService;

    public CartController(CartService cartService) {
        this.cartService = cartService;
    }

    @GetMapping("/list")
    public ApiResponse<List<CartItemView>> getCartList(HttpSession session) {
        return ApiResponse.success(cartService.findByUserId(userId(session)));
    }

    @PostMapping("/add")
    public ApiResponse<Void> addToCart(@RequestParam Long productId,
                                       @RequestParam(required = false) Long skuId,
                                       @RequestParam Integer quantity,
                                       HttpSession session) {
        cartService.addToCart(userId(session), productId, skuId, quantity);
        return ApiResponse.success();
    }

    @PutMapping("/update/quantity")
    public ApiResponse<Void> updateQuantity(@RequestParam Long cartId, @RequestParam Integer quantity,
                                            HttpSession session) {
        cartService.updateQuantity(userId(session), cartId, quantity);
        return ApiResponse.success();
    }

    @PutMapping("/update/sku")
    public ApiResponse<Void> updateSku(@RequestParam Long cartId, @RequestParam Long skuId,
                                       HttpSession session) {
        cartService.switchSku(userId(session), cartId, skuId);
        return ApiResponse.success();
    }

    @DeleteMapping("/delete/{id}")
    public ApiResponse<Void> deleteCartItem(@PathVariable Long id, HttpSession session) {
        cartService.delete(userId(session), id);
        return ApiResponse.success();
    }

    @DeleteMapping("/batch")
    public ApiResponse<Integer> batchDelete(@RequestParam String cartIds, HttpSession session) {
        return ApiResponse.success(cartService.deleteBatch(userId(session), parseCartIds(cartIds, null)));
    }

    @DeleteMapping("/invalid")
    public ApiResponse<Integer> removeInvalid(HttpSession session) {
        return ApiResponse.success(cartService.removeInvalid(userId(session)));
    }

    @GetMapping("/count")
    public ApiResponse<Integer> count(HttpSession session) {
        return ApiResponse.success(cartService.countTotalQuantity(userId(session)));
    }

    @DeleteMapping("/clear")
    public ApiResponse<Void> clearCart(HttpSession session) {
        cartService.clearByUserId(userId(session));
        return ApiResponse.success();
    }

    @GetMapping("/checkout")
    public ApiResponse<CheckoutView> checkout(@RequestParam(required = false) String cartIds,
                                              @RequestParam(required = false) List<Long> cartIdList,
                                              HttpSession session) {
        List<Long> ids = parseCartIds(cartIds, cartIdList);
        return ApiResponse.success(cartService.checkout(userId(session), ids));
    }

    private List<Long> parseCartIds(String cartIds, List<Long> cartIdList) {
        if (cartIdList != null && !cartIdList.isEmpty()) {
            return cartIdList;
        }
        if (cartIds == null || cartIds.trim().isEmpty()) {
            return Collections.emptyList();
        }
        try {
            return Arrays.stream(cartIds.split(","))
                    .map(String::trim)
                    .filter(value -> !value.isEmpty())
                    .map(Long::valueOf)
                    .collect(Collectors.toList());
        } catch (NumberFormatException ex) {
            throw com.example.ecommerce.common.BusinessException.badRequest("购物车项 ID 格式不正确");
        }
    }

    private Long userId(HttpSession session) {
        User user = CurrentUser.get(session);
        return user.getId();
    }
}
