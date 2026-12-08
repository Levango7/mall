package com.example.ecommerce.payment;

import com.example.ecommerce.common.BusinessException;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 按支付单保存的 provider 路由到对应渠道。注册表只保存已成功初始化的渠道。
 */
public class PaymentGatewayRegistry {
    private final Map<String, PaymentGateway> gateways;
    private final String defaultProvider;

    public PaymentGatewayRegistry(Map<String, PaymentGateway> gateways, String defaultProvider) {
        Map<String, PaymentGateway> copy = new LinkedHashMap<>();
        if (gateways != null) {
            gateways.forEach((key, value) -> copy.put(normalize(key), value));
        }
        this.gateways = Collections.unmodifiableMap(copy);
        this.defaultProvider = normalize(defaultProvider);
        if (!this.gateways.containsKey(this.defaultProvider)) {
            throw new IllegalStateException("默认支付渠道未启用: " + defaultProvider);
        }
    }

    public PaymentGateway get(String provider) {
        String key = normalize(provider);
        PaymentGateway gateway = gateways.get(key);
        if (gateway == null) {
            throw BusinessException.conflict("PAYMENT_CHANNEL_DISABLED", "支付渠道未启用或不存在: " + key);
        }
        return gateway;
    }

    public PaymentGateway getDefault() {
        return gateways.get(defaultProvider);
    }

    public String defaultProvider() {
        return defaultProvider;
    }

    public boolean supports(String provider) {
        return gateways.containsKey(normalize(provider));
    }

    public List<ChannelView> channelViews() {
        List<ChannelView> views = new ArrayList<>();
        for (Map.Entry<String, PaymentGateway> entry : gateways.entrySet()) {
            views.add(new ChannelView(entry.getKey(), displayName(entry.getKey()),
                    entry.getKey().equals(defaultProvider)));
        }
        return views;
    }

    public static String normalize(String provider) {
        return provider == null ? "" : provider.trim().toUpperCase();
    }

    private String displayName(String provider) {
        if ("ALIPAY".equals(provider)) {
            return "支付宝";
        }
        if ("WECHAT".equals(provider)) {
            return "微信支付";
        }
        if ("DOUYIN".equals(provider)) {
            return "抖音支付";
        }
        if ("MOCK".equals(provider)) {
            return "本地模拟支付";
        }
        return provider;
    }

    public static class ChannelView {
        private final String provider;
        private final String displayName;
        private final boolean defaultChannel;

        public ChannelView(String provider, String displayName, boolean defaultChannel) {
            this.provider = provider;
            this.displayName = displayName;
            this.defaultChannel = defaultChannel;
        }

        public String getProvider() { return provider; }
        public String getDisplayName() { return displayName; }
        public boolean isDefaultChannel() { return defaultChannel; }
    }
}
