package com.example.ecommerce.dto;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

/** 可售 SKU 展示项 */
public class SkuView {
    private Long id;
    private String skuCode;
    private String specText;
    private BigDecimal price;
    private Integer stock;
    private String image;
    private Integer status;
    private List<Long> specValueIds = new ArrayList<>();

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public String getSkuCode() { return skuCode; }
    public void setSkuCode(String skuCode) { this.skuCode = skuCode; }
    public String getSpecText() { return specText; }
    public void setSpecText(String specText) { this.specText = specText; }
    public BigDecimal getPrice() { return price; }
    public void setPrice(BigDecimal price) { this.price = price; }
    public Integer getStock() { return stock; }
    public void setStock(Integer stock) { this.stock = stock; }
    public String getImage() { return image; }
    public void setImage(String image) { this.image = image; }
    public Integer getStatus() { return status; }
    public void setStatus(Integer status) { this.status = status; }
    public List<Long> getSpecValueIds() { return specValueIds; }
    public void setSpecValueIds(List<Long> specValueIds) { this.specValueIds = specValueIds; }
}
