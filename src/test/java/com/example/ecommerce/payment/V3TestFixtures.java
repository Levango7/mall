package com.example.ecommerce.payment;

import com.fasterxml.jackson.databind.ObjectMapper;

import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/** 仅用于测试的 RSA 密钥、AES-GCM 通知和签名头构造。 */
final class V3TestFixtures {
    static final String APP_ID = "wx_test_app_0001";
    static final String MCH_ID = "1900000001";
    static final String MERCHANT_SERIAL = "TEST_MERCHANT_SERIAL";
    static final String PLATFORM_SERIAL = "TEST_PLATFORM_SERIAL";
    static final byte[] AES_KEY = "0123456789abcdef0123456789abcdef".getBytes(StandardCharsets.UTF_8);

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private V3TestFixtures() {
    }

    static KeyPair rsaKeyPair() {
        try {
            KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
            generator.initialize(2048);
            return generator.generateKeyPair();
        } catch (Exception ex) {
            throw new IllegalStateException(ex);
        }
    }

    static String privateKeyPem(KeyPair pair) {
        return Base64.getEncoder().encodeToString(pair.getPrivate().getEncoded());
    }

    static String publicKeyPem(KeyPair pair) {
        return Base64.getEncoder().encodeToString(pair.getPublic().getEncoded());
    }

    static SignedNotification signedNotification(KeyPair platformKey, String headerPrefix,
                                                   String eventType, String resourceType,
                                                   Object plainData) throws Exception {
        String plain = MAPPER.writeValueAsString(plainData);
        String nonce = "notify-nonce-0001";
        String associatedData = "transaction";
        String ciphertext = encrypt(plain, nonce, associatedData);
        Map<String, Object> resource = new LinkedHashMap<>();
        resource.put("original_type", resourceType);
        resource.put("algorithm", "AEAD-AES-256-GCM");
        resource.put("ciphertext", ciphertext);
        resource.put("associated_data", associatedData);
        resource.put("nonce", nonce);

        Map<String, Object> envelope = new LinkedHashMap<>();
        envelope.put("id", "EVT" + System.currentTimeMillis());
        envelope.put("event_type", eventType);
        envelope.put("resource_type", "encrypt-resource");
        envelope.put("resource", resource);
        String body = MAPPER.writeValueAsString(envelope);
        String timestamp = String.valueOf(System.currentTimeMillis() / 1000L);
        String signature = V3Crypto.sign(platformKey.getPrivate(), timestamp + "\n" + nonce + "\n" + body + "\n");

        Map<String, String> headers = new LinkedHashMap<>();
        headers.put(headerPrefix + "-Timestamp", timestamp);
        headers.put(headerPrefix + "-Nonce", nonce);
        headers.put(headerPrefix + "-Signature", signature);
        headers.put(headerPrefix + "-Serial", PLATFORM_SERIAL);
        return new SignedNotification(body, headers);
    }

    static String encrypt(String plain, String nonce, String associatedData) throws Exception {
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(AES_KEY, "AES"),
                new GCMParameterSpec(128, nonce.getBytes(StandardCharsets.UTF_8)));
        cipher.updateAAD(associatedData.getBytes(StandardCharsets.UTF_8));
        return Base64.getEncoder().encodeToString(cipher.doFinal(plain.getBytes(StandardCharsets.UTF_8)));
    }

    static Map<String, Object> paymentData(String paymentNo, int totalFen, String state) {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("appid", APP_ID);
        data.put("mchid", MCH_ID);
        data.put("out_trade_no", paymentNo);
        data.put("transaction_id", "420000" + System.currentTimeMillis());
        data.put("trade_state", state);
        Map<String, Object> amount = new LinkedHashMap<>();
        amount.put("total", totalFen);
        amount.put("currency", "CNY");
        data.put("amount", amount);
        return data;
    }

    static Map<String, Object> refundData(String paymentNo, String refundNo, int refundFen, String status) {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("appid", APP_ID);
        data.put("mchid", MCH_ID);
        data.put("out_trade_no", paymentNo);
        data.put("out_refund_no", refundNo);
        data.put("transaction_id", "420000" + System.currentTimeMillis());
        data.put("refund_id", "500000" + System.currentTimeMillis());
        data.put("refund_status", status);
        data.put("status", status);
        Map<String, Object> amount = new LinkedHashMap<>();
        amount.put("refund", refundFen);
        amount.put("total", 799900);
        amount.put("currency", "CNY");
        data.put("amount", amount);
        return data;
    }

    static final class SignedNotification {
        final String body;
        final Map<String, String> headers;

        SignedNotification(String body, Map<String, String> headers) {
            this.body = body;
            this.headers = headers;
        }
    }
}
