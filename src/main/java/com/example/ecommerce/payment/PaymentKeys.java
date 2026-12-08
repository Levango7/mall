package com.example.ecommerce.payment;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.security.KeyFactory;
import java.security.PrivateKey;
import java.security.PublicKey;
import java.security.cert.CertificateFactory;
import java.security.cert.X509Certificate;
import java.security.spec.PKCS8EncodedKeySpec;
import java.security.spec.X509EncodedKeySpec;
import java.util.Base64;

/** 从环境变量或仓库外文件加载密钥；不得在日志中输出密钥内容。 */
public final class PaymentKeys {
    private PaymentKeys() {
    }

    public static String readSecret(String inline, String path) {
        if (isNotBlank(inline)) {
            return inline.trim();
        }
        if (isNotBlank(path)) {
            try {
                return new String(Files.readAllBytes(Paths.get(path.trim())), StandardCharsets.UTF_8).trim();
            } catch (IOException ex) {
                throw new IllegalStateException("读取支付密钥文件失败: " + path, ex);
            }
        }
        return null;
    }

    public static PrivateKey loadPrivateKey(String pem) {
        String normalized = normalizePem(pem)
                .replaceAll("-----BEGIN [A-Z ]+-----", "")
                .replaceAll("-----END [A-Z ]+-----", "")
                .replaceAll("\\s", "");
        try {
            byte[] der = Base64.getDecoder().decode(normalized);
            return KeyFactory.getInstance("RSA").generatePrivate(new PKCS8EncodedKeySpec(der));
        } catch (Exception ex) {
            throw new IllegalStateException("商户 RSA 私钥格式不正确，需为 PKCS#8 PEM", ex);
        }
    }

    public static PublicKey loadPublicKey(String pem) {
        if (pem == null) {
            throw new IllegalArgumentException("平台公钥/证书不能为空");
        }
        if (pem.contains("BEGIN CERTIFICATE")) {
            try {
                CertificateFactory factory = CertificateFactory.getInstance("X.509");
                X509Certificate certificate = (X509Certificate) factory.generateCertificate(
                        new java.io.ByteArrayInputStream(pem.getBytes(StandardCharsets.UTF_8)));
                return certificate.getPublicKey();
            } catch (Exception ex) {
                throw new IllegalStateException("平台 X.509 证书格式不正确", ex);
            }
        }
        String normalized = normalizePem(pem)
                .replaceAll("-----BEGIN [A-Z ]+-----", "")
                .replaceAll("-----END [A-Z ]+-----", "")
                .replaceAll("\\s", "");
        try {
            byte[] der = Base64.getDecoder().decode(normalized);
            return KeyFactory.getInstance("RSA").generatePublic(new X509EncodedKeySpec(der));
        } catch (Exception ex) {
            throw new IllegalStateException("平台 RSA 公钥格式不正确", ex);
        }
    }

    public static byte[] loadAesKey(String secret, int expectedBytes) {
        if (secret == null) {
            throw new IllegalArgumentException("回调对称密钥不能为空");
        }
        byte[] bytes = secret.getBytes(StandardCharsets.UTF_8);
        if (bytes.length != expectedBytes) {
            throw new IllegalArgumentException("回调对称密钥长度必须为 " + expectedBytes + " 字节");
        }
        return bytes;
    }

    public static String normalizePem(String pem) {
        return pem == null ? "" : pem.replace("\\n", "\n").trim();
    }

    public static boolean isNotBlank(String value) {
        return value != null && !value.trim().isEmpty();
    }

    public static String required(String value, String name) {
        if (!isNotBlank(value)) {
            throw new IllegalStateException("缺少必要支付配置: " + name);
        }
        return value.trim();
    }
}
