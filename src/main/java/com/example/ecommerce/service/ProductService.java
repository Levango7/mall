package com.example.ecommerce.service;

import com.example.ecommerce.dto.PageView;
import com.example.ecommerce.entity.Product;

import java.math.BigDecimal;
import java.util.List;

public interface ProductService {
    Product findById(Long id);
    List<Product> findAll();

    /** 商品分页搜索；status 为空表示不限状态（管理端），C 端固定传 1 */
    PageView<Product> findPage(String keyword, Integer categoryId, Integer status, int page, int size);

    /** C 端商品分页搜索：支持价格区间与排序（default/newest/price_asc/price_desc） */
    PageView<Product> findPage(String keyword, Integer categoryId, Integer status, int page, int size,
                               BigDecimal minPrice, BigDecimal maxPrice, String sort);

    Product add(Product product);
    void update(Product product);

    /** 删除商品；已配置 SKU 的商品转为下架，避免破坏历史订单与 SKU 关系 */
    void delete(Long id);
}
