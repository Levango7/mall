package com.example.ecommerce.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** 当前登录用户更新联系资料请求；用户名与角色不在此接口中修改 */
public class ProfileUpdateRequest {
    @NotBlank(message = "邮箱不能为空")
    @Email(message = "邮箱格式不正确")
    @Size(max = 100, message = "邮箱不能超过 100 个字符")
    private String email;

    @NotBlank(message = "手机号不能为空")
    @Pattern(regexp = "^[0-9+\\- ]{6,20}$", message = "手机号格式不正确")
    private String phone;

    @NotBlank(message = "地址不能为空")
    @Size(max = 200, message = "地址不能超过 200 个字符")
    private String address;

    public String getEmail() { return email; }
    public void setEmail(String email) { this.email = email; }
    public String getPhone() { return phone; }
    public void setPhone(String phone) { this.phone = phone; }
    public String getAddress() { return address; }
    public void setAddress(String address) { this.address = address; }
}
