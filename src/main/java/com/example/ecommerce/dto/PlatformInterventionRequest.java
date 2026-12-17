package com.example.ecommerce.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public class PlatformInterventionRequest {
    @NotBlank(message = "请填写申请平台介入的原因")
    @Size(max = 200, message = "原因不能超过 200 个字符")
    private String reason;

    public String getReason() { return reason; }
    public void setReason(String reason) { this.reason = reason; }
}
