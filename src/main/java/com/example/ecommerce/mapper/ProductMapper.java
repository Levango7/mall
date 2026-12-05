package com.example.ecommerce.mapper;

import com.example.ecommerce.entity.Product;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.Collection;
import java.util.List;

@Mapper
public interface ProductMapper {
    Product findById(Long id);
    List<Product> findAll();
    List<Product> findByIds(@Param("ids") Collection<Long> ids);
    void insert(Product product);
    void update(Product product);
    void delete(Long id);
    int decreaseStock(@Param("productId") Long productId, @Param("quantity") int quantity);
    int increaseStock(@Param("productId") Long productId, @Param("quantity") int quantity);
}
