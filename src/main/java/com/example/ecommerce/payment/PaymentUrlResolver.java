package com.example.ecommerce.payment;

import org.springframework.stereotype.Component;

import jakarta.servlet.http.HttpServletRequest;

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
        return resolve(request, null);
    }

    public PaymentUrls resolve(HttpServletRequest request, String provider) {
        String base = request.getScheme() + "://" + request.getServerName()
                + ":" + request.getServerPort() + request.getContextPath();
        String normalized = PaymentGatewayRegistry.normalize(provider);
        String defaultNotify = "WECHAT".equals(normalized)
                ? base + "/api/payment/notify/wechat"
                : "DOUYIN".equals(normalized)
                ? base + "/api/payment/notify/douyin"
                : base + "/api/payment/notify";
        String channelNotify = "WECHAT".equals(normalized)
                ? properties.getWechat().getNotifyUrl()
                : "DOUYIN".equals(normalized) ? properties.getDouyin().getNotifyUrl() : "";
        String channelReturn = "WECHAT".equals(normalized)
                ? properties.getWechat().getReturnUrl()
                : "DOUYIN".equals(normalized) ? properties.getDouyin().getReturnUrl() : "";
        // 旧的全局 notify-url 只兼容支付宝/模拟表单入口；微信/抖音必须使用各自入口，
        // 不能把支付宝回调地址误发给新渠道。
        String notifyUrl = isNotBlank(channelNotify) ? channelNotify.trim()
                : (!"WECHAT".equals(normalized) && !"DOUYIN".equals(normalized)
                && isNotBlank(properties.getNotifyUrl())) ? properties.getNotifyUrl().trim()
                : defaultNotify;
        String returnUrl = isNotBlank(channelReturn) ? channelReturn.trim()
                : isNotBlank(properties.getReturnUrl())
                ? properties.getReturnUrl().trim() : base + "/api/payment/return";
        return new PaymentUrls(notifyUrl, returnUrl, request.getContextPath(), base, request.getRemoteAddr());
    }

    private boolean isNotBlank(String value) {
        return value != null && !value.trim().isEmpty();
    }
}
