package com.example.ecommerce.payment;

/** 渠道返回了可解析的非成功 HTTP 响应。 */
public class ChannelApiException extends RuntimeException {
    private final int httpStatus;
    private final String code;
    private final boolean responseVerified;

    public ChannelApiException(int httpStatus, String code, String message, boolean responseVerified) {
        super(message);
        this.httpStatus = httpStatus;
        this.code = code;
        this.responseVerified = responseVerified;
    }

    public int getHttpStatus() { return httpStatus; }
    public String getCode() { return code; }
    public boolean isResponseVerified() { return responseVerified; }
}
