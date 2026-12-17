package com.example.ecommerce.mapper;

import com.example.ecommerce.entity.Product;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.math.BigDecimal;
import java.util.Collection;
import java.util.List;

@Mapper
public interface ProductMapper {
    Product findById(Long id);
    List<Product> findAll();
    /** 全量商品 ID，用于启动时预热布隆过滤器 */
    List<Long> findAllIds();
    List<Product> findByIds(@Param("ids") Collection<Long> ids);

    /** 商品分页查询；status 为空时不过滤状态（管理端），keyword 同时匹配名称与描述 */
    List<Product> findPage(@Param("keyword") String keyword,
                           @Param("categoryId") Integer categoryId,
                           @Param("status") Integer status,
                           @Param("minPrice") BigDecimal minPrice,
                           @Param("maxPrice") BigDecimal maxPrice,
                           @Param("sort") String sort,
                           @Param("offset") int offset,
                           @Param("limit") int limit);

    long countPage(@Param("keyword") String keyword,
                   @Param("categoryId") Integer categoryId,
                   @Param("status") Integer status,
                   @Param("minPrice") BigDecimal minPrice,
                   @Param("maxPrice") BigDecimal maxPrice);

    void insert(Product product);
    void update(Product product);
    void delete(Long id);
    int updateStatus(@Param("id") Long id, @Param("status") Integer status);

    /** 统计在售且库存不高于阈值的低库存商品数 */
    long countLowStock(@Param("threshold") int threshold);

    /** 查询在售低库存商品，按库存升序 */
    List<Product> findLowStock(@Param("threshold") int threshold, @Param("limit") int limit);

    /** 多规格商品维护 SKU 后回写展示价格与汇总库存 */
    int updateSkuAggregate(@Param("id") Long id,
                           @Param("price") BigDecimal price,
                           @Param("stock") int stock);

    int decreaseStock(@Param("productId") Long productId, @Param("quantity") int quantity);
    int increaseStock(@Param("productId") Long productId, @Param("quantity") int quantity);
}
