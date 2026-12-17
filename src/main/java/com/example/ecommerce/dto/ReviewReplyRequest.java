package com.example.ecommerce.dto;

import jakarta.validation.constraints.Size;

/** 管理端回复商品评价请求；replyContent 为空表示清除已有回复 */
public class ReviewReplyRequest {
    @Size(max = 300, message = "商家回复不能超过 300 个字符")
    private String replyContent;

    public String getReplyContent() { return replyContent; }
    public void setReplyContent(String replyContent) { this.replyContent = replyContent; }
}
