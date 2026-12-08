package com.example.ecommerce.payment;

import java.util.Collections;
import java.util.Map;

/**
 * 与 Servlet 无关的原始通知。支付宝使用 formParams，微信/抖音使用 rawBody + headers。
 * provider 由回调路径确定，不接受报文中的渠道字段。
 */
public class PaymentNotification {
    private final String provider;
    private final String rawBody;
    private final Map<String, String> headers;
    private final Map<String, String> formParams;

    public PaymentNotification(String provider, String rawBody,
                                Map<String, String> headers, Map<String, String> formParams) {
        this.provider = provider;
        this.rawBody = rawBody == null ? "" : rawBody;
        this.headers = headers == null ? Collections.emptyMap() : headers;
        this.formParams = formParams == null ? Collections.emptyMap() : formParams;
    }

    public static PaymentNotification form(String provider, Map<String, String> params) {
        return new PaymentNotification(provider, "", Collections.emptyMap(), params);
    }

    public static PaymentNotification json(String provider, String rawBody, Map<String, String> headers) {
        return new PaymentNotification(provider, rawBody, headers, Collections.emptyMap());
    }

    public String getProvider() { return provider; }
    public String getRawBody() { return rawBody; }
    public Map<String, String> getHeaders() { return headers; }
    public Map<String, String> getFormParams() { return formParams; }

    public String header(String name) {
        if (name == null) {
            return null;
        }
        for (Map.Entry<String, String> entry : headers.entrySet()) {
            if (name.equalsIgnoreCase(entry.getKey())) {
                return entry.getValue();
            }
        }
        return null;
    }
}
