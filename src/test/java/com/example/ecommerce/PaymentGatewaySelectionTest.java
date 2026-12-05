package com.example.ecommerce;

import com.example.ecommerce.config.PaymentConfig;
import com.example.ecommerce.payment.AlipayPaymentGateway;
import com.example.ecommerce.payment.MockPaymentGateway;
import com.example.ecommerce.payment.PaymentGateway;
import com.example.ecommerce.payment.PaymentGatewayProperties;
import org.junit.jupiter.api.Test;

import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.util.Base64;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * 支付渠道选择逻辑：凭证齐备时使用支付宝，否则回退本地模拟网关；显式指定支付宝但缺凭证时启动失败。
 */
class PaymentGatewaySelectionTest {
    private final PaymentConfig paymentConfig = new PaymentConfig();

    @Test
    void autoWithoutCredentialsFallsBackToMockGateway() {
        PaymentGatewayProperties properties = new PaymentGatewayProperties();
        properties.setProvider("auto");

        PaymentGateway gateway = paymentConfig.paymentGateway(properties);

        assertThat(gateway).isInstanceOf(MockPaymentGateway.class);
        assertThat(gateway.provider()).isEqualTo("MOCK");
    }

    @Test
    void mockProviderUsesMockGateway() {
        PaymentGatewayProperties properties = new PaymentGatewayProperties();
        properties.setProvider("mock");

        assertThat(paymentConfig.paymentGateway(properties)).isInstanceOf(MockPaymentGateway.class);
    }

    @Test
    void alipayProviderWithoutCredentialsFailsFast() {
        PaymentGatewayProperties properties = new PaymentGatewayProperties();
        properties.setProvider("alipay");

        assertThatThrownBy(() -> paymentConfig.paymentGateway(properties))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("缺少支付宝凭证");
    }

    @Test
    void unsupportedProviderFailsFast() {
        PaymentGatewayProperties properties = new PaymentGatewayProperties();
        properties.setProvider("wechat");

        assertThatThrownBy(() -> paymentConfig.paymentGateway(properties))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void autoWithCredentialsUsesAlipayGateway() throws Exception {
        KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
        generator.initialize(2048);
        KeyPair keyPair = generator.generateKeyPair();

        PaymentGatewayProperties properties = new PaymentGatewayProperties();
        properties.setProvider("auto");
        properties.getAlipay().setGateway("https://openapi-sandbox.dl.alipaydev.com/gateway.do");
        properties.getAlipay().setAppId("2021000000000000");
        properties.getAlipay().setPrivateKey(Base64.getEncoder().encodeToString(keyPair.getPrivate().getEncoded()));
        properties.getAlipay().setPublicKey(Base64.getEncoder().encodeToString(keyPair.getPublic().getEncoded()));

        PaymentGateway gateway = paymentConfig.paymentGateway(properties);

        assertThat(gateway).isInstanceOf(AlipayPaymentGateway.class);
        assertThat(gateway.provider()).isEqualTo("ALIPAY");
        assertThat(gateway.appId()).isEqualTo("2021000000000000");
    }
}
