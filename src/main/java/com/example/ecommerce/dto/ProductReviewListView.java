package com.example.ecommerce.dto;

import java.math.BigDecimal;
import java.util.List;

/** 商品评价列表：分页明细 + 平均分与评价总数 */
public class ProductReviewListView {
    private List<ProductReviewView> items;
    private int page;
    private int size;
    private long total;
    private int totalPages;
    private BigDecimal averageRating;
    private long reviewCount;

    public ProductReviewListView(List<ProductReviewView> items, int page, int size, long total,
                                 BigDecimal averageRating) {
        this.items = items;
        this.page = page;
        this.size = size;
        this.total = total;
        this.totalPages = size <= 0 ? 0 : (int) ((total + size - 1) / size);
        this.averageRating = averageRating == null ? BigDecimal.ZERO : averageRating;
        this.reviewCount = total;
    }

    public List<ProductReviewView> getItems() { return items; }
    public int getPage() { return page; }
    public int getSize() { return size; }
    public long getTotal() { return total; }
    public int getTotalPages() { return totalPages; }
    public BigDecimal getAverageRating() { return averageRating; }
    public long getReviewCount() { return reviewCount; }
}
