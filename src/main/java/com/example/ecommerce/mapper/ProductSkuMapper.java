package com.example.ecommerce.mapper;

import com.example.ecommerce.entity.ProductSku;
import com.example.ecommerce.entity.ProductSkuSpec;
import com.example.ecommerce.entity.ProductSpec;
import com.example.ecommerce.entity.ProductSpecValue;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.Collection;
import java.util.List;

@Mapper
public interface ProductSkuMapper {
    ProductSku findById(Long id);
    ProductSku findBySkuCode(String skuCode);
    List<ProductSku> findByIds(@Param("ids") Collection<Long> ids);
    List<ProductSku> findByProductId(Long productId);
    int countByProductId(Long productId);
    List<ProductSpec> findSpecsByProductId(Long productId);
    List<ProductSpecValue> findSpecValuesByProductId(Long productId);
    List<ProductSkuSpec> findSkuSpecsBySkuIds(@Param("skuIds") Collection<Long> skuIds);
    List<ProductSkuSpec> findSkuSpecsByProductId(Long productId);

    void insertSpec(ProductSpec spec);
    void insertSpecValue(ProductSpecValue value);
    void insertSku(ProductSku sku);
    void insertSkuSpec(ProductSkuSpec relation);
    int updateSku(ProductSku sku);

    int decreaseStock(@Param("skuId") Long skuId, @Param("productId") Long productId,
                      @Param("quantity") int quantity);
    int increaseStock(@Param("skuId") Long skuId, @Param("quantity") int quantity);

    /** SKU 库存变化后，将多规格商品汇总库存重算为全部 SKU 库存之和 */
    int increaseProductStockBySkuStock(@Param("productId") Long productId);
}
