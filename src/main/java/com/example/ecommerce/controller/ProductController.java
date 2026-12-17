package com.example.ecommerce.controller;

import com.example.ecommerce.common.ApiResponse;
import com.example.ecommerce.common.BusinessException;
import com.example.ecommerce.common.CurrentUser;
import com.example.ecommerce.dto.PageView;
import com.example.ecommerce.dto.ProductSkuView;
import com.example.ecommerce.dto.SkuConfigRequest;
import com.example.ecommerce.dto.SkuUpdateRequest;
import com.example.ecommerce.entity.Product;
import com.example.ecommerce.entity.User;
import com.example.ecommerce.service.ProductService;
import com.example.ecommerce.service.ProductSkuService;
import org.springframework.web.bind.annotation.*;

import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;
import java.math.BigDecimal;
import java.util.List;

@RestController
@RequestMapping("/api/product")
public class ProductController {
    private final ProductService productService;
    private final ProductSkuService productSkuService;

    public ProductController(ProductService productService, ProductSkuService productSkuService) {
        this.productService = productService;
        this.productSkuService = productSkuService;
    }

    @GetMapping("/list")
    public ApiResponse<List<Product>> getProductList() {
        return ApiResponse.success(productService.findAll());
    }

    /** C 端商品分页搜索，只返回上架商品；支持价格区间与排序 */
    @GetMapping("/page")
    public ApiResponse<PageView<Product>> page(@RequestParam(defaultValue = "1") int page,
                                               @RequestParam(defaultValue = "12") int size,
                                               @RequestParam(required = false) String keyword,
                                               @RequestParam(required = false) Integer categoryId,
                                               @RequestParam(required = false) BigDecimal minPrice,
                                               @RequestParam(required = false) BigDecimal maxPrice,
                                               @RequestParam(required = false) String sort) {
        return ApiResponse.success(productService.findPage(keyword, categoryId, 1, page, size,
                minPrice, maxPrice, sort));
    }

    /** 管理端商品分页搜索，可按状态筛选 */
    @GetMapping("/admin/page")
    public ApiResponse<PageView<Product>> adminPage(@RequestParam(defaultValue = "1") int page,
                                                    @RequestParam(defaultValue = "10") int size,
                                                    @RequestParam(required = false) String keyword,
                                                    @RequestParam(required = false) Integer categoryId,
                                                    @RequestParam(required = false) Integer status,
                                                    HttpSession session) {
        requireAdmin(session);
        return ApiResponse.success(productService.findPage(keyword, categoryId, status, page, size));
    }

    @GetMapping("/detail/{id}")
    public ApiResponse<Product> getProductDetail(@PathVariable Long id) {
        Product product = productService.findById(id);
        if (product == null) {
            throw BusinessException.notFound("商品不存在");
        }
        return ApiResponse.success(product);
    }

    @GetMapping("/{productId}/skus")
    public ApiResponse<ProductSkuView> getProductSkus(@PathVariable Long productId) {
        return ApiResponse.success(productSkuService.getProductSkus(productId));
    }

    @PostMapping("/add")
    public ApiResponse<Product> addProduct(@RequestBody Product product, HttpSession session) {
        requireAdmin(session);
        return ApiResponse.success(productService.add(product));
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

    /** 为无 SKU 商品配置规格并生成 SKU */
    @PostMapping("/{productId}/skus/config")
    public ApiResponse<Void> configureSkus(@PathVariable Long productId,
                                           @Valid @RequestBody SkuConfigRequest request,
                                           HttpSession session) {
        requireAdmin(session);
        productSkuService.configureSkus(productId, request);
        return ApiResponse.success();
    }

    /** 维护现有 SKU */
    @PutMapping("/{productId}/skus/{skuId}")
    public ApiResponse<Void> updateSku(@PathVariable Long productId,
                                       @PathVariable Long skuId,
                                       @Valid @RequestBody SkuUpdateRequest request,
                                       HttpSession session) {
        requireAdmin(session);
        productSkuService.updateSku(productId, skuId, request);
        return ApiResponse.success();
    }

    private void requireAdmin(HttpSession session) {
        User user = CurrentUser.get(session);
        CurrentUser.requireAdmin(user);
    }
}
