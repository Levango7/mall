package com.example.ecommerce.dto;

import java.math.BigDecimal;

public class CartItemView {
    private Long id;
    private Long userId;
    private Long productId;
    private Long skuId;
    private String skuCode;
    private String skuSpec;
    private String skuImage;
    private Integer quantity;
    private String productName;
    private BigDecimal price;
    private String image;
    private Integer stock;
    private Integer status;
    private BigDecimal subtotal;
    private boolean available;
    private String unavailableReason;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public Long getUserId() { return userId; }
    public void setUserId(Long userId) { this.userId = userId; }
    public Long getProductId() { return productId; }
    public void setProductId(Long productId) { this.productId = productId; }
    public Long getSkuId() { return skuId; }
    public void setSkuId(Long skuId) { this.skuId = skuId; }
    public String getSkuCode() { return skuCode; }
    public void setSkuCode(String skuCode) { this.skuCode = skuCode; }
    public String getSkuSpec() { return skuSpec; }
    public void setSkuSpec(String skuSpec) { this.skuSpec = skuSpec; }
    public String getSkuImage() { return skuImage; }
    public void setSkuImage(String skuImage) { this.skuImage = skuImage; }
    public Integer getQuantity() { return quantity; }
    public void setQuantity(Integer quantity) { this.quantity = quantity; }
    public String getProductName() { return productName; }
    public void setProductName(String productName) { this.productName = productName; }
    public BigDecimal getPrice() { return price; }
    public void setPrice(BigDecimal price) { this.price = price; }
    public String getImage() { return image; }
    public void setImage(String image) { this.image = image; }
    public Integer getStock() { return stock; }
    public void setStock(Integer stock) { this.stock = stock; }
    public Integer getStatus() { return status; }
    public void setStatus(Integer status) { this.status = status; }
    public BigDecimal getSubtotal() { return subtotal; }
    public void setSubtotal(BigDecimal subtotal) { this.subtotal = subtotal; }
    public boolean isAvailable() { return available; }
    public void setAvailable(boolean available) { this.available = available; }
    public String getUnavailableReason() { return unavailableReason; }
    public void setUnavailableReason(String unavailableReason) { this.unavailableReason = unavailableReason; }
}
