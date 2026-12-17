package com.example.ecommerce.dto;

import java.math.BigDecimal;

/** 经营概览：低库存商品摘要 */
public class DashboardLowStockProduct {
    private Long id;
    private String name;
    private BigDecimal price;
    private Integer stock;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    public BigDecimal getPrice() { return price; }
    public void setPrice(BigDecimal price) { this.price = price; }
    public Integer getStock() { return stock; }
    public void setStock(Integer stock) { this.stock = stock; }
}
