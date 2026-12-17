package com.example.ecommerce.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.util.List;

/**
 * 为尚未启用 SKU 的商品配置规格并生成 SKU。
 * SKU 通过 specName + value 定位规格值，由服务端生成规格值主键。
 */
public class SkuConfigRequest {
    @NotEmpty(message = "至少配置一个规格项")
    @Size(max = 3, message = "最多支持 3 个规格项")
    private List<@Valid SpecConfig> specs;

    @NotEmpty(message = "至少配置一个 SKU")
    @Size(max = 200, message = "单个商品最多 200 个 SKU")
    private List<@Valid SkuItem> skus;

    public List<SpecConfig> getSpecs() { return specs; }
    public void setSpecs(List<SpecConfig> specs) { this.specs = specs; }
    public List<SkuItem> getSkus() { return skus; }
    public void setSkus(List<SkuItem> skus) { this.skus = skus; }

    public static class SpecConfig {
        @NotBlank(message = "规格名称不能为空")
        @Size(max = 50, message = "规格名称不能超过 50 个字符")
        private String name;

        @NotEmpty(message = "规格至少包含一个规格值")
        @Size(max = 50, message = "单个规格最多 50 个规格值")
        private List<@Valid ValueConfig> values;

        public String getName() { return name; }
        public void setName(String name) { this.name = name; }
        public List<ValueConfig> getValues() { return values; }
        public void setValues(List<ValueConfig> values) { this.values = values; }
    }

    public static class ValueConfig {
        @NotBlank(message = "规格值不能为空")
        @Size(max = 50, message = "规格值不能超过 50 个字符")
        private String value;

        @Size(max = 500, message = "规格值图片地址不能超过 500 个字符")
        private String image;

        public String getValue() { return value; }
        public void setValue(String value) { this.value = value; }
        public String getImage() { return image; }
        public void setImage(String image) { this.image = image; }
    }

    public static class SkuItem {
        @Size(max = 64, message = "SKU 编码不能超过 64 个字符")
        private String skuCode;

        @NotNull(message = "SKU 价格不能为空")
        @DecimalMin(value = "0.00", message = "SKU 价格不能为负数")
        private BigDecimal price;

        @NotNull(message = "SKU 库存不能为空")
        @Min(value = 0, message = "SKU 库存不能为负数")
        private Integer stock;

        @Size(max = 500, message = "SKU 图片地址不能超过 500 个字符")
        private String image;

        /** 0 下架，1 在售；为空默认在售 */
        private Integer status;

        @NotEmpty(message = "每个 SKU 必须选择一个规格值组合")
        private List<@Valid SpecSelection> specValues;

        public String getSkuCode() { return skuCode; }
        public void setSkuCode(String skuCode) { this.skuCode = skuCode; }
        public BigDecimal getPrice() { return price; }
        public void setPrice(BigDecimal price) { this.price = price; }
        public Integer getStock() { return stock; }
        public void setStock(Integer stock) { this.stock = stock; }
        public String getImage() { return image; }
        public void setImage(String image) { this.image = image; }
        public Integer getStatus() { return status; }
        public void setStatus(Integer status) { this.status = status; }
        public List<SpecSelection> getSpecValues() { return specValues; }
        public void setSpecValues(List<SpecSelection> specValues) { this.specValues = specValues; }
    }

    public static class SpecSelection {
        @NotBlank(message = "规格名称不能为空")
        private String specName;

        @NotBlank(message = "规格值不能为空")
        private String value;

        public String getSpecName() { return specName; }
        public void setSpecName(String specName) { this.specName = specName; }
        public String getValue() { return value; }
        public void setValue(String value) { this.value = value; }
    }
}
