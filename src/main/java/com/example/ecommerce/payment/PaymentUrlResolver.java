package com.example.ecommerce.payment;

import org.springframework.stereotype.Component;

import javax.servlet.http.HttpServletRequest;

/**
 * 解析回调地址：配置了固定地址时优先使用（真实沙箱需公网可达），
 * 否则按当前请求推导，避免本地改端口后回调地址失效。
 */
@Component
public class PaymentUrlResolver {
    private final PaymentGatewayProperties properties;

    public PaymentUrlResolver(PaymentGatewayProperties properties) {
        this.properties = properties;
    }

    public PaymentUrls resolve(HttpServletRequest request) {
        String base = request.getScheme() + "://" + request.getServerName()
                + ":" + request.getServerPort() + request.getContextPath();
        String notifyUrl = isNotBlank(properties.getNotifyUrl())
                ? properties.getNotifyUrl().trim() : base + "/api/payment/notify";
        String returnUrl = isNotBlank(properties.getReturnUrl())
                ? properties.getReturnUrl().trim() : base + "/api/payment/return";
        return new PaymentUrls(notifyUrl, returnUrl, request.getContextPath());
    }

    private boolean isNotBlank(String value) {
        return value != null && !value.trim().isEmpty();
    }
}
