package com.example.ecommerce.mapper;

import com.example.ecommerce.entity.Category;
import org.apache.ibatis.annotations.Mapper;

import java.util.List;

@Mapper
public interface CategoryMapper {
    /** 启用中的分类，按排序号升序 */
    List<Category> findActive();

    /** 全部分类，供管理端使用 */
    List<Category> findAll();

    Category findById(Long id);

    Category findByName(String name);

    int countProducts(Long categoryId);

    void insert(Category category);

    int update(Category category);

    int delete(Long id);
}
