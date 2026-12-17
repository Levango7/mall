package com.example.ecommerce.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** 未支付订单修改收货信息 */
public class UpdateOrderAddressRequest {
    @NotBlank(message = "收货人不能为空")
    @Size(max = 50, message = "收货人姓名不能超过 50 个字符")
    private String recipientName;

    @NotBlank(message = "收货电话不能为空")
    @Size(max = 20, message = "收货电话不能超过 20 个字符")
    private String recipientPhone;

    @NotBlank(message = "收货地址不能为空")
    @Size(max = 255, message = "收货地址不能超过 255 个字符")
    private String recipientAddress;

    public String getRecipientName() { return recipientName; }
    public void setRecipientName(String recipientName) { this.recipientName = recipientName; }
    public String getRecipientPhone() { return recipientPhone; }
    public void setRecipientPhone(String recipientPhone) { this.recipientPhone = recipientPhone; }
    public String getRecipientAddress() { return recipientAddress; }
    public void setRecipientAddress(String recipientAddress) { this.recipientAddress = recipientAddress; }
}
