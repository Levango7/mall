package com.example.ecommerce.entity;

import java.io.Serializable;

/** SKU 与规格值的组合关系；specName/specValue 为查询时联表填充的展示字段 */
public class ProductSkuSpec implements Serializable {
    private Long skuId;
    private Long specId;
    private Long specValueId;
    private String specName;
    private String specValue;

    public Long getSkuId() { return skuId; }
    public void setSkuId(Long skuId) { this.skuId = skuId; }
    public Long getSpecId() { return specId; }
    public void setSpecId(Long specId) { this.specId = specId; }
    public Long getSpecValueId() { return specValueId; }
    public void setSpecValueId(Long specValueId) { this.specValueId = specValueId; }
    public String getSpecName() { return specName; }
    public void setSpecName(String specName) { this.specName = specName; }
    public String getSpecValue() { return specValue; }
    public void setSpecValue(String specValue) { this.specValue = specValue; }
}
