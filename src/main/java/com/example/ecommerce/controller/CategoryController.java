package com.example.ecommerce.controller;

import com.example.ecommerce.common.ApiResponse;
import com.example.ecommerce.common.BusinessException;
import com.example.ecommerce.common.CurrentUser;
import com.example.ecommerce.dto.CategoryRequest;
import com.example.ecommerce.entity.Category;
import com.example.ecommerce.entity.User;
import com.example.ecommerce.service.CategoryService;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;
import java.util.List;

@RestController
@RequestMapping("/api/category")
public class CategoryController {
    private final CategoryService categoryService;

    public CategoryController(CategoryService categoryService) {
        this.categoryService = categoryService;
    }

    /** 公开分类列表，供首页筛选和商品表单使用 */
    @GetMapping("/list")
    public ApiResponse<List<Category>> list() {
        return ApiResponse.success(categoryService.listActive());
    }

    /** 管理端分类列表，包含停用分类 */
    @GetMapping("/admin/list")
    public ApiResponse<List<Category>> adminList(HttpSession session) {
        requireAdmin(session);
        return ApiResponse.success(categoryService.listAll());
    }

    @PostMapping("/add")
    public ApiResponse<Category> add(@Valid @RequestBody CategoryRequest request, HttpSession session) {
        requireAdmin(session);
        return ApiResponse.success(categoryService.create(request));
    }

    @PutMapping("/update/{id}")
    public ApiResponse<Category> update(@PathVariable Long id,
                                        @Valid @RequestBody CategoryRequest request,
                                        HttpSession session) {
        requireAdmin(session);
        return ApiResponse.success(categoryService.update(id, request));
    }

    @DeleteMapping("/delete/{id}")
    public ApiResponse<Void> delete(@PathVariable Long id, HttpSession session) {
        requireAdmin(session);
        categoryService.delete(id);
        return ApiResponse.success();
    }

    private void requireAdmin(HttpSession session) {
        User user = CurrentUser.get(session);
        if (user == null) {
            throw BusinessException.unauthorized("请先登录");
        }
        CurrentUser.requireAdmin(user);
    }
}
