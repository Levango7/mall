package com.example.ecommerce.payment;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.security.PublicKey;

/** 验证 V3 风格通知原始报文，并解密 resource.ciphertext。 */
public final class V3NotificationVerifier {
    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

    private V3NotificationVerifier() {
    }

    public static VerifiedNotification verifyAndDecrypt(PaymentNotification notification, String headerPrefix,
                                                        PublicKey publicKey, String expectedSerial,
                                                        byte[] aesKey) {
        String timestamp = notification.header(headerPrefix + "-Timestamp");
        String nonce = notification.header(headerPrefix + "-Nonce");
        String signature = notification.header(headerPrefix + "-Signature");
        String serial = notification.header(headerPrefix + "-Serial");
        if (!PaymentKeys.isNotBlank(timestamp) || !PaymentKeys.isNotBlank(nonce)
                || !PaymentKeys.isNotBlank(signature)) {
            throw new NotificationParseException("SIGN_INVALID", "通知缺少签名头");
        }
        if (PaymentKeys.isNotBlank(expectedSerial) && !expectedSerial.equalsIgnoreCase(serial)) {
            throw new NotificationParseException("CERT_SERIAL_MISMATCH", "通知证书序列号不匹配");
        }
        if (!V3Crypto.timestampFresh(timestamp)) {
            throw new NotificationParseException("TIMESTAMP_INVALID", "通知时间戳超出允许范围");
        }
        String rawBody = notification.getRawBody();
        String message = timestamp + "\n" + nonce + "\n" + rawBody + "\n";
        if (!V3Crypto.verify(publicKey, message, signature)) {
            throw new NotificationParseException("SIGN_INVALID", "通知验签失败");
        }

        try {
            JsonNode envelope = OBJECT_MAPPER.readTree(rawBody);
            JsonNode resource = envelope.path("resource");
            String ciphertext = resource.path("ciphertext").asText(null);
            String nonceValue = resource.path("nonce").asText(null);
            String associatedData = resource.path("associated_data").asText(null);
            if (!PaymentKeys.isNotBlank(ciphertext) || !PaymentKeys.isNotBlank(nonceValue)) {
                throw new NotificationParseException("NOTIFY_FORMAT_INVALID", "通知缺少加密资源");
            }
            String plain = V3Crypto.decryptAesGcm(aesKey, nonceValue, associatedData, ciphertext);
            JsonNode data = OBJECT_MAPPER.readTree(plain);
            return new VerifiedNotification(envelope.path("id").asText(null),
                    envelope.path("event_type").asText(null), data);
        } catch (NotificationParseException ex) {
            throw ex;
        } catch (SecurityException ex) {
            throw new NotificationParseException("DECRYPT_FAILED", "通知解密失败", ex);
        } catch (Exception ex) {
            throw new NotificationParseException("NOTIFY_FORMAT_INVALID", "通知报文格式不正确", ex);
        }
    }

    public static final class VerifiedNotification {
        private final String eventId;
        private final String eventType;
        private final JsonNode data;

        public VerifiedNotification(String eventId, String eventType, JsonNode data) {
            this.eventId = eventId;
            this.eventType = eventType;
            this.data = data;
        }

        public String getEventId() { return eventId; }
        public String getEventType() { return eventType; }
        public JsonNode getData() { return data; }
    }
}
