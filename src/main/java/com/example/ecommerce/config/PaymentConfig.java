package com.example.ecommerce.config;

import com.alipay.api.AlipayClient;
import com.alipay.api.DefaultAlipayClient;
import com.example.ecommerce.payment.AlipayPaymentGateway;
import com.example.ecommerce.payment.MockPaymentGateway;
import com.example.ecommerce.payment.PaymentGateway;
import com.example.ecommerce.payment.PaymentGatewayProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;

@Configuration
@EnableConfigurationProperties(PaymentGatewayProperties.class)
public class PaymentConfig {
    private static final Logger log = LoggerFactory.getLogger(PaymentConfig.class);

    @Bean
    public PaymentGateway paymentGateway(PaymentGatewayProperties properties) {
        String provider = properties.getProvider() == null
                ? "auto" : properties.getProvider().trim().toLowerCase();
        PaymentGatewayProperties.Alipay alipay = properties.getAlipay();
        String privateKey = resolveKey(alipay.getPrivateKey(), alipay.getPrivateKeyPath());
        String publicKey = resolveKey(alipay.getPublicKey(), alipay.getPublicKeyPath());
        boolean credentialsReady = isNotBlank(alipay.getAppId())
                && isNotBlank(alipay.getGateway())
                && privateKey != null && publicKey != null;

        if ("alipay".equals(provider)) {
            if (!credentialsReady) {
                throw new IllegalStateException(
                        "app.payment.provider=alipay，但缺少支付宝凭证（app-id / gateway / private-key / public-key）");
            }
            return buildAlipay(alipay, privateKey, publicKey);
        }
        if ("mock".equals(provider)) {
            log.warn("支付渠道固定为本地模拟网关，仅用于本地演示，不可用于真实收款");
            return new MockPaymentGateway();
        }
        if (!"auto".equals(provider)) {
            throw new IllegalStateException("不支持的支付渠道配置: " + provider);
        }
        if (credentialsReady) {
            return buildAlipay(alipay, privateKey, publicKey);
        }
        log.warn("未配置支付宝凭证，支付渠道使用本地模拟网关，仅用于本地演示，不可用于真实收款");
        return new MockPaymentGateway();
    }

    private PaymentGateway buildAlipay(PaymentGatewayProperties.Alipay alipay,
                                       String privateKey, String publicKey) {
        String charset = isNotBlank(alipay.getCharset()) ? alipay.getCharset() : "UTF-8";
        String signType = isNotBlank(alipay.getSignType()) ? alipay.getSignType() : "RSA2";
        AlipayClient client = new DefaultAlipayClient(alipay.getGateway(), alipay.getAppId(),
                privateKey, "json", charset, publicKey, signType);
        log.info("支付渠道使用支付宝网关: {}", alipay.getGateway());
        return new AlipayPaymentGateway(client, alipay.getAppId(), publicKey, charset, signType);
    }

    private String resolveKey(String inline, String path) {
        if (isNotBlank(inline)) {
            return normalize(inline);
        }
        if (isNotBlank(path)) {
            try {
                return normalize(new String(Files.readAllBytes(Paths.get(path.trim())), StandardCharsets.UTF_8));
            } catch (IOException ex) {
                throw new IllegalStateException("读取支付密钥文件失败: " + path, ex);
            }
        }
        return null;
    }

    private String normalize(String key) {
        return key.replace("\\n", "")
                .replaceAll("-----BEGIN [A-Z ]+-----", "")
                .replaceAll("-----END [A-Z ]+-----", "")
                .replaceAll("\\s", "");
    }

    private boolean isNotBlank(String value) {
        return value != null && !value.trim().isEmpty();
    }
}
