package com.example.ecommerce.dto;

import jakarta.validation.constraints.Size;

/**
 * 异常支付单人工处理请求。
 */
public class PaymentReviewRequest {
    @Size(max = 200, message = "处理备注不能超过 200 个字符")
    private String remark;

    public String getRemark() { return remark; }
    public void setRemark(String remark) { this.remark = remark; }
}
