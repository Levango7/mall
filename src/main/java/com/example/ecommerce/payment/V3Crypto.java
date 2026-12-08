package com.example.ecommerce.payment;

import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.PrivateKey;
import java.security.PublicKey;
import java.security.Signature;
import java.util.Base64;

/** 微信/抖音 V3 风格接口共用的 RSA-SHA256 与 AES-256-GCM 原语。 */
public final class V3Crypto {
    private static final int GCM_TAG_BITS = 128;
    private static final long MAX_CLOCK_SKEW_SECONDS = 300L;

    private V3Crypto() {
    }

    public static String sign(PrivateKey privateKey, String message) {
        try {
            Signature signature = Signature.getInstance("SHA256withRSA");
            signature.initSign(privateKey);
            signature.update(message.getBytes(StandardCharsets.UTF_8));
            return Base64.getEncoder().encodeToString(signature.sign());
        } catch (Exception ex) {
            throw new IllegalStateException("支付请求签名失败", ex);
        }
    }

    public static boolean verify(PublicKey publicKey, String message, String signatureBase64) {
        if (publicKey == null || message == null || signatureBase64 == null) {
            return false;
        }
        try {
            byte[] signature = Base64.getDecoder().decode(signatureBase64);
            Signature verifier = Signature.getInstance("SHA256withRSA");
            verifier.initVerify(publicKey);
            verifier.update(message.getBytes(StandardCharsets.UTF_8));
            return verifier.verify(signature);
        } catch (Exception ex) {
            return false;
        }
    }

    public static String decryptAesGcm(byte[] key, String nonce, String associatedData, String ciphertext) {
        try {
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            SecretKeySpec keySpec = new SecretKeySpec(key, "AES");
            GCMParameterSpec parameterSpec = new GCMParameterSpec(GCM_TAG_BITS,
                    nonce.getBytes(StandardCharsets.UTF_8));
            cipher.init(Cipher.DECRYPT_MODE, keySpec, parameterSpec);
            if (associatedData != null) {
                cipher.updateAAD(associatedData.getBytes(StandardCharsets.UTF_8));
            }
            byte[] plain = cipher.doFinal(Base64.getDecoder().decode(ciphertext));
            return new String(plain, StandardCharsets.UTF_8);
        } catch (Exception ex) {
            throw new SecurityException("支付通知密文解密失败", ex);
        }
    }

    public static boolean timestampFresh(String timestamp) {
        try {
            long value = Long.parseLong(timestamp);
            long now = System.currentTimeMillis() / 1000L;
            return Math.abs(now - value) <= MAX_CLOCK_SKEW_SECONDS;
        } catch (NumberFormatException ex) {
            return false;
        }
    }
}
