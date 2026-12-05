package com.example.ecommerce.controller;

import com.example.ecommerce.common.ApiResponse;
import com.example.ecommerce.common.CurrentUser;
import com.example.ecommerce.entity.Product;
import com.example.ecommerce.entity.User;
import com.example.ecommerce.service.ProductService;
import org.springframework.web.bind.annotation.*;

import javax.servlet.http.HttpSession;
import java.util.List;

@RestController
@RequestMapping("/api/product")
public class ProductController {
    private final ProductService productService;

    public ProductController(ProductService productService) {
        this.productService = productService;
    }

    @GetMapping("/list")
    public ApiResponse<List<Product>> getProductList() {
        return ApiResponse.success(productService.findAll());
    }

    @GetMapping("/detail/{id}")
    public ApiResponse<Product> getProductDetail(@PathVariable Long id) {
        Product product = productService.findById(id);
        if (product == null) {
            throw com.example.ecommerce.common.BusinessException.notFound("商品不存在");
        }
        return ApiResponse.success(product);
    }

    @PostMapping("/add")
    public ApiResponse<Void> addProduct(@RequestBody Product product, HttpSession session) {
        requireAdmin(session);
        productService.add(product);
        return ApiResponse.success();
    }

    @PutMapping("/update")
    public ApiResponse<Void> updateProduct(@RequestBody Product product, HttpSession session) {
        requireAdmin(session);
        productService.update(product);
        return ApiResponse.success();
    }

    @DeleteMapping("/delete/{id}")
    public ApiResponse<Void> deleteProduct(@PathVariable Long id, HttpSession session) {
        requireAdmin(session);
        productService.delete(id);
        return ApiResponse.success();
    }

    private void requireAdmin(HttpSession session) {
        User user = CurrentUser.get(session);
        CurrentUser.requireAdmin(user);
    }
}
