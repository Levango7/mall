package com.example.ecommerce.payment;

/** 通知缺少字段、签名无效、解密失败或身份/事件不合法。 */
public class NotificationParseException extends RuntimeException {
    private final String resultCode;

    public NotificationParseException(String resultCode, String message) {
        super(message);
        this.resultCode = resultCode;
    }

    public NotificationParseException(String resultCode, String message, Throwable cause) {
        super(message, cause);
        this.resultCode = resultCode;
    }

    public String getResultCode() { return resultCode; }
}
