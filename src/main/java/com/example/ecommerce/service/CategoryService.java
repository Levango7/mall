package com.example.ecommerce.service;

import com.example.ecommerce.dto.CategoryRequest;
import com.example.ecommerce.entity.Category;

import java.util.List;

public interface CategoryService {
    /** 启用中的分类，供首页筛选与商品表单使用 */
    List<Category> listActive();

    /** 全部分类，供管理端使用 */
    List<Category> listAll();

    Category create(CategoryRequest request);

    Category update(Long id, CategoryRequest request);

    /** 删除分类；存在商品引用时拒绝删除 */
    void delete(Long id);
}
