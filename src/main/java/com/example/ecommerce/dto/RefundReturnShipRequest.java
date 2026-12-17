package com.example.ecommerce.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** 买家填写退货物流 */
public class RefundReturnShipRequest {
    @NotBlank(message = "物流公司不能为空")
    @Size(max = 50, message = "物流公司名称不能超过 50 个字符")
    private String shippingCompany;

    @NotBlank(message = "运单号不能为空")
    @Size(max = 64, message = "运单号不能超过 64 个字符")
    private String shippingNo;

    public String getShippingCompany() { return shippingCompany; }
    public void setShippingCompany(String shippingCompany) { this.shippingCompany = shippingCompany; }
    public String getShippingNo() { return shippingNo; }
    public void setShippingNo(String shippingNo) { this.shippingNo = shippingNo; }
}
