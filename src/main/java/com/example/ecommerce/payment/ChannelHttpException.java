package com.example.ecommerce.payment;

/** 网络、TLS、超时或响应解析异常；通常意味着渠道结果未知。 */
public class ChannelHttpException extends RuntimeException {
    public ChannelHttpException(String message, Throwable cause) {
        super(message, cause);
    }
}
