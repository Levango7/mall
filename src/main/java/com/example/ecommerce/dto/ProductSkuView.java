package com.example.ecommerce.dto;

import java.util.ArrayList;
import java.util.List;

/** 商品规格选择数据：规格项 + 规格值 + SKU 列表 */
public class ProductSkuView {
    private Long productId;
    private boolean hasSku;
    private List<SpecView> specs = new ArrayList<>();
    private List<SkuView> skus = new ArrayList<>();

    public Long getProductId() { return productId; }
    public void setProductId(Long productId) { this.productId = productId; }
    public boolean isHasSku() { return hasSku; }
    public void setHasSku(boolean hasSku) { this.hasSku = hasSku; }
    public List<SpecView> getSpecs() { return specs; }
    public void setSpecs(List<SpecView> specs) { this.specs = specs; }
    public List<SkuView> getSkus() { return skus; }
    public void setSkus(List<SkuView> skus) { this.skus = skus; }
}
