package com.example.ecommerce.dto;

import jakarta.validation.constraints.Size;

public class AfterSaleTicketAuditRequest {
    @Size(max = 200, message = "处理备注不能超过 200 字")
    private String remark;

    public String getRemark() {
        return remark;
    }

    public void setRemark(String remark) {
        this.remark = remark;
    }
}
