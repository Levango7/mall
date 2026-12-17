package com.example.ecommerce.service.impl;

import com.example.ecommerce.cache.CategoryCache;
import com.example.ecommerce.common.BusinessException;
import com.example.ecommerce.dto.CategoryRequest;
import com.example.ecommerce.entity.Category;
import com.example.ecommerce.mapper.CategoryMapper;
import com.example.ecommerce.service.CategoryService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
public class CategoryServiceImpl implements CategoryService {
    private final CategoryMapper categoryMapper;
    private final CategoryCache categoryCache;

    public CategoryServiceImpl(CategoryMapper categoryMapper, CategoryCache categoryCache) {
        this.categoryMapper = categoryMapper;
        this.categoryCache = categoryCache;
    }

    @Override
    public List<Category> listActive() {
        return categoryCache.getActiveList(categoryMapper::findActive);
    }

    @Override
    public List<Category> listAll() {
        return categoryMapper.findAll();
    }

    @Override
    @Transactional
    public Category create(CategoryRequest request) {
        String name = normalizeName(request.getName());
        if (categoryMapper.findByName(name) != null) {
            throw BusinessException.conflict("CATEGORY_NAME_EXISTS", "分类名称已存在");
        }
        Category category = new Category();
        category.setName(name);
        category.setSortNo(request.getSortNo() == null ? 0 : request.getSortNo());
        category.setStatus(normalizeStatus(request.getStatus(), 1));
        categoryMapper.insert(category);
        categoryCache.evictActiveList();
        return categoryMapper.findById(category.getId());
    }

    @Override
    @Transactional
    public Category update(Long id, CategoryRequest request) {
        Category existing = requireCategory(id);
        String name = normalizeName(request.getName());
        Category sameName = categoryMapper.findByName(name);
        if (sameName != null && !sameName.getId().equals(id)) {
            throw BusinessException.conflict("CATEGORY_NAME_EXISTS", "分类名称已存在");
        }
        existing.setName(name);
        if (request.getSortNo() != null) {
            existing.setSortNo(request.getSortNo());
        }
        if (request.getStatus() != null) {
            existing.setStatus(normalizeStatus(request.getStatus(), 1));
        }
        categoryMapper.update(existing);
        categoryCache.evictActiveList();
        return categoryMapper.findById(id);
    }

    @Override
    @Transactional
    public void delete(Long id) {
        requireCategory(id);
        if (categoryMapper.countProducts(id) > 0) {
            throw BusinessException.conflict("CATEGORY_IN_USE", "该分类下仍有商品，请先调整商品分类");
        }
        categoryMapper.delete(id);
        categoryCache.evictActiveList();
    }

    private Category requireCategory(Long id) {
        if (id == null) {
            throw BusinessException.badRequest("分类 ID 不能为空");
        }
        Category category = categoryMapper.findById(id);
        if (category == null) {
            throw BusinessException.notFound("分类不存在");
        }
        return category;
    }

    private String normalizeName(String name) {
        String value = name == null ? "" : name.trim();
        if (value.isEmpty()) {
            throw BusinessException.badRequest("分类名称不能为空");
        }
        if (value.length() > 50) {
            throw BusinessException.badRequest("分类名称不能超过 50 个字符");
        }
        return value;
    }

    private int normalizeStatus(Integer status, int defaultValue) {
        if (status == null) {
            return defaultValue;
        }
        if (status != 0 && status != 1) {
            throw BusinessException.badRequest("分类状态不正确");
        }
        return status;
    }
}
