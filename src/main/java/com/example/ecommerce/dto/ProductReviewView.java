package com.example.ecommerce.dto;

import com.example.ecommerce.entity.ProductReview;

import java.util.Date;

public class ProductReviewView {
    private Long id;
    private Long orderItemId;
    private Long productId;
    private Integer rating;
    private String content;
    private Boolean anonymous;
    private String displayName;
    private String skuName;
    private Date createTime;
    private String replyContent;
    private Date replyTime;

    public static ProductReviewView from(ProductReview review, String displayName, String skuName) {
        ProductReviewView view = new ProductReviewView();
        view.id = review.getId();
        view.orderItemId = review.getOrderItemId();
        view.productId = review.getProductId();
        view.rating = review.getRating();
        view.content = review.getContent();
        view.anonymous = review.getAnonymous();
        view.displayName = displayName;
        view.skuName = skuName;
        view.createTime = review.getCreateTime();
        view.replyContent = review.getReplyContent();
        view.replyTime = review.getReplyTime();
        return view;
    }

    public Long getId() { return id; }
    public Long getOrderItemId() { return orderItemId; }
    public Long getProductId() { return productId; }
    public Integer getRating() { return rating; }
    public String getContent() { return content; }
    public Boolean getAnonymous() { return anonymous; }
    public String getDisplayName() { return displayName; }
    public String getSkuName() { return skuName; }
    public Date getCreateTime() { return createTime; }
    public String getReplyContent() { return replyContent; }
    public Date getReplyTime() { return replyTime; }
}
