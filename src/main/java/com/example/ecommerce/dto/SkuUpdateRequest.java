package com.example.ecommerce.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;

/** 现有 SKU 的价格、库存、图片与上下架维护 */
public class SkuUpdateRequest {
    @NotNull(message = "SKU 价格不能为空")
    @DecimalMin(value = "0.00", message = "SKU 价格不能为负数")
    private BigDecimal price;

    @NotNull(message = "SKU 库存不能为空")
    @Min(value = 0, message = "SKU 库存不能为负数")
    private Integer stock;

    @Size(max = 500, message = "SKU 图片地址不能超过 500 个字符")
    private String image;

    /** 0 下架，1 在售；为空时保持原状态 */
    private Integer status;

    public BigDecimal getPrice() { return price; }
    public void setPrice(BigDecimal price) { this.price = price; }
    public Integer getStock() { return stock; }
    public void setStock(Integer stock) { this.stock = stock; }
    public String getImage() { return image; }
    public void setImage(String image) { this.image = image; }
    public Integer getStatus() { return status; }
    public void setStatus(Integer status) { this.status = status; }
}
