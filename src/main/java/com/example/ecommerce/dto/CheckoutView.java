package com.example.ecommerce.dto;

import java.math.BigDecimal;
import java.util.List;

public class CheckoutView {
    private List<CartItemView> items;
    private BigDecimal totalAmount;
    private boolean allAvailable;

    public CheckoutView(List<CartItemView> items, BigDecimal totalAmount, boolean allAvailable) {
        this.items = items;
        this.totalAmount = totalAmount;
        this.allAvailable = allAvailable;
    }

    public List<CartItemView> getItems() { return items; }
    public BigDecimal getTotalAmount() { return totalAmount; }
    public boolean isAllAvailable() { return allAvailable; }
}
