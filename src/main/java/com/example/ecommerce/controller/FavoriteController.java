package com.example.ecommerce.controller;

import com.example.ecommerce.common.ApiResponse;
import com.example.ecommerce.common.CurrentUser;
import com.example.ecommerce.dto.FavoriteView;
import com.example.ecommerce.dto.PageView;
import com.example.ecommerce.entity.User;
import com.example.ecommerce.service.ProductFavoriteService;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import jakarta.servlet.http.HttpSession;

@RestController
@RequestMapping("/api/favorite")
public class FavoriteController {
    private final ProductFavoriteService productFavoriteService;

    public FavoriteController(ProductFavoriteService productFavoriteService) {
        this.productFavoriteService = productFavoriteService;
    }

    @GetMapping("/page")
    public ApiResponse<PageView<FavoriteView>> page(@RequestParam(defaultValue = "1") int page,
                                                    @RequestParam(defaultValue = "12") int size,
                                                    HttpSession session) {
        User user = CurrentUser.get(session);
        return ApiResponse.success(productFavoriteService.page(user.getId(), page, size));
    }

    @GetMapping("/status/{productId}")
    public ApiResponse<Boolean> status(@PathVariable Long productId, HttpSession session) {
        User user = CurrentUser.get(session);
        return ApiResponse.success(productFavoriteService.isFavorite(user.getId(), productId));
    }

    /** 收藏商品；重复收藏幂等返回成功 */
    @PostMapping("/{productId}")
    public ApiResponse<Void> add(@PathVariable Long productId, HttpSession session) {
        User user = CurrentUser.get(session);
        productFavoriteService.add(user.getId(), productId);
        return ApiResponse.success();
    }

    /** 取消收藏；未收藏时同样幂等返回成功 */
    @DeleteMapping("/{productId}")
    public ApiResponse<Void> remove(@PathVariable Long productId, HttpSession session) {
        User user = CurrentUser.get(session);
        productFavoriteService.remove(user.getId(), productId);
        return ApiResponse.success();
    }
}
