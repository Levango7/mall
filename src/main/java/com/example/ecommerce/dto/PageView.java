package com.example.ecommerce.dto;

import java.util.List;

/** 通用分页结果 */
public class PageView<T> {
    private List<T> items;
    private int page;
    private int size;
    private long total;
    private int totalPages;

    public PageView(List<T> items, int page, int size, long total) {
        this.items = items;
        this.page = page;
        this.size = size;
        this.total = total;
        this.totalPages = size <= 0 ? 0 : (int) ((total + size - 1) / size);
    }

    public List<T> getItems() { return items; }
    public int getPage() { return page; }
    public int getSize() { return size; }
    public long getTotal() { return total; }
    public int getTotalPages() { return totalPages; }
}
