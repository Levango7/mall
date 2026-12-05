package com.example.ecommerce.dto;

import com.example.ecommerce.entity.OrderItem;

import java.math.BigDecimal;

public class OrderItemView {
    private Long id;
    private Long orderId;
    private Long productId;
    private String productName;
    private BigDecimal price;
    private Integer quantity;
    private BigDecimal subtotal;

    public static OrderItemView from(OrderItem item) {
        OrderItemView view = new OrderItemView();
        view.id = item.getId();
        view.orderId = item.getOrderId();
        view.productId = item.getProductId();
        view.productName = item.getProductName();
        view.price = item.getPrice();
        view.quantity = item.getQuantity();
        view.subtotal = item.getPrice().multiply(BigDecimal.valueOf(item.getQuantity()));
        return view;
    }

    public Long getId() { return id; }
    public Long getOrderId() { return orderId; }
    public Long getProductId() { return productId; }
    public String getProductName() { return productName; }
    public BigDecimal getPrice() { return price; }
    public Integer getQuantity() { return quantity; }
    public BigDecimal getSubtotal() { return subtotal; }
}
