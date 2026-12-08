package com.example.ecommerce.service;

import com.example.ecommerce.dto.ProductSkuView;
import com.example.ecommerce.dto.SkuConfigRequest;
import com.example.ecommerce.dto.SkuUpdateRequest;

public interface ProductSkuService {
    /** 查询商品规格项、规格值与 SKU 列表；单规格商品返回 hasSku=false */
    ProductSkuView getProductSkus(Long productId);

    /** 为尚未启用 SKU 的商品配置规格并生成 SKU */
    void configureSkus(Long productId, SkuConfigRequest request);

    /** 维护现有 SKU 的价格、库存、图片与上下架状态 */
    void updateSku(Long productId, Long skuId, SkuUpdateRequest request);
}
