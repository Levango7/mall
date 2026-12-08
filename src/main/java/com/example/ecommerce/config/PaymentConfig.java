package com.example.ecommerce.config;

import com.example.ecommerce.payment.AlipayPaymentGateway;
import com.example.ecommerce.payment.DouyinPaymentGateway;
import com.example.ecommerce.payment.MockPaymentGateway;
import com.example.ecommerce.payment.PaymentGateway;
import com.example.ecommerce.payment.PaymentGatewayProperties;
import com.example.ecommerce.payment.PaymentGatewayRegistry;
import com.example.ecommerce.payment.PaymentKeys;
import com.example.ecommerce.payment.WechatPaymentGateway;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Configuration
@EnableConfigurationProperties(PaymentGatewayProperties.class)
public class PaymentConfig {
    private static final Logger log = LoggerFactory.getLogger(PaymentConfig.class);

    @Bean
    public PaymentGatewayRegistry paymentGatewayRegistry(PaymentGatewayProperties properties,
                                                         Environment environment) {
        return buildRegistry(properties, isProduction(environment));
    }

    /** 保留默认网关 Bean，供既有测试和本地模拟确认逻辑使用。 */
    @Bean
    public PaymentGateway paymentGateway(PaymentGatewayRegistry registry) {
        return registry.getDefault();
    }

    /** 供渠道选择单元测试直接调用（按非生产环境处理）。 */
    public PaymentGateway paymentGateway(PaymentGatewayProperties properties) {
        return buildRegistry(properties).getDefault();
    }

    public PaymentGatewayRegistry buildRegistry(PaymentGatewayProperties properties) {
        return buildRegistry(properties, false);
    }

    public PaymentGatewayRegistry buildRegistry(PaymentGatewayProperties properties, boolean production) {
        String selection = properties.getProvider() == null
                ? "auto" : properties.getProvider().trim().toLowerCase();
        Map<String, PaymentGateway> gateways = new LinkedHashMap<>();
        List<String> requested = splitProviders(selection);
        boolean auto = requested.size() == 1 && "auto".equals(requested.get(0));

        if (auto) {
            if (alipayReady(properties.getAlipay())) {
                addAlipay(gateways, properties);
            }
            if (wechatReady(properties.getWechat())) {
                addWechat(gateways, properties);
            }
            if (douyinReady(properties.getDouyin())) {
                addDouyin(gateways, properties);
            }
            if (gateways.isEmpty()) {
                if (production) {
                    // 生产环境禁止静默回退模拟网关，避免缺凭证时仍可被"模拟支付"刷成已支付。
                    throw new IllegalStateException("生产环境 app.payment.provider=auto 未找到可用真实支付渠道；"
                            + "请配置真实渠道凭证，或显式设置 APP_PAYMENT_PROVIDER=mock（仅限演示）");
                }
                gateways.put(MockPaymentGateway.PROVIDER, new MockPaymentGateway());
                log.warn("未配置任何真实支付凭证，支付渠道使用本地模拟网关，仅用于本地演示，不可用于真实收款");
            }
        } else {
            for (String provider : requested) {
                switch (provider) {
                    case "alipay":
                        if (!alipayReady(properties.getAlipay())) {
                            throw new IllegalStateException("缺少支付宝凭证：app-id / gateway / private-key / public-key");
                        }
                        addAlipay(gateways, properties);
                        break;
                    case "wechat":
                        if (!wechatReady(properties.getWechat())) {
                            throw missing("wechat", "app-id / mch-id / merchant-serial-no / private-key / public-key / api-v3-key");
                        }
                        addWechat(gateways, properties);
                        break;
                    case "douyin":
                        if (!douyinReady(properties.getDouyin())) {
                            throw missing("douyin", "app-id / mch-id / merchant-serial-no / private-key / public-key / encrypt-key");
                        }
                        addDouyin(gateways, properties);
                        break;
                    case "mock":
                        gateways.put(MockPaymentGateway.PROVIDER, new MockPaymentGateway());
                        log.warn("支付渠道已显式固定为本地模拟网关，仅用于本地演示，不可用于真实收款");
                        break;
                    default:
                        throw new IllegalStateException("不支持的支付渠道配置: " + provider);
                }
            }
        }

        String configuredDefault = PaymentGatewayRegistry.normalize(properties.getDefaultProvider());
        String defaultProvider;
        if (PaymentKeys.isNotBlank(configuredDefault)) {
            defaultProvider = configuredDefault;
        } else if (gateways.containsKey("ALIPAY")) {
            defaultProvider = "ALIPAY";
        } else {
            defaultProvider = gateways.keySet().iterator().next();
        }
        if (!gateways.containsKey(defaultProvider)) {
            throw new IllegalStateException("默认支付渠道未启用: " + defaultProvider);
        }
        log.info("已启用支付渠道: {}，默认渠道: {}", gateways.keySet(), defaultProvider);
        return new PaymentGatewayRegistry(gateways, defaultProvider);
    }

    private List<String> splitProviders(String selection) {
        List<String> providers = new ArrayList<>();
        for (String part : selection.split(",")) {
            String value = part.trim().toLowerCase();
            if (!value.isEmpty()) {
                providers.add(value);
            }
        }
        if (providers.isEmpty()) {
            throw new IllegalStateException("app.payment.provider 不能为空");
        }
        return providers;
    }

    private IllegalStateException missing(String provider, String required) {
        return new IllegalStateException("app.payment.provider 包含 " + provider
                + "，但缺少必要支付凭证（" + required + "）");
    }

    private boolean alipayReady(PaymentGatewayProperties.Alipay config) {
        return PaymentKeys.isNotBlank(config.getAppId())
                && PaymentKeys.isNotBlank(config.getGateway())
                && hasKey(config.getPrivateKey(), config.getPrivateKeyPath())
                && hasKey(config.getPublicKey(), config.getPublicKeyPath());
    }

    private boolean wechatReady(PaymentGatewayProperties.Wechat config) {
        return PaymentKeys.isNotBlank(config.getAppId())
                && PaymentKeys.isNotBlank(config.getMchId())
                && PaymentKeys.isNotBlank(config.getMerchantSerialNo())
                && (PaymentKeys.isNotBlank(config.getPublicKeyId())
                    || PaymentKeys.isNotBlank(config.getPlatformSerialNo()))
                && hasKey(config.getPrivateKey(), config.getPrivateKeyPath())
                && hasKey(config.getPublicKey(), config.getPublicKeyPath())
                && hasKey(config.getApiV3Key(), config.getApiV3KeyPath());
    }

    private boolean douyinReady(PaymentGatewayProperties.Douyin config) {
        return PaymentKeys.isNotBlank(config.getAppId())
                && PaymentKeys.isNotBlank(config.getMchId())
                && PaymentKeys.isNotBlank(config.getMerchantSerialNo())
                && PaymentKeys.isNotBlank(config.getPlatformSerialNo())
                && hasKey(config.getPrivateKey(), config.getPrivateKeyPath())
                && hasKey(config.getPublicKey(), config.getPublicKeyPath())
                && hasKey(config.getEncryptKey(), config.getEncryptKeyPath());
    }

    private boolean hasKey(String inline, String path) {
        return PaymentKeys.isNotBlank(inline) || PaymentKeys.isNotBlank(path);
    }

    private boolean isProduction(Environment environment) {
        return environment != null && environment.acceptsProfiles(Profiles.of("prod", "production"));
    }

    private String requiredKey(String inline, String path, String name) {
        return PaymentKeys.required(PaymentKeys.readSecret(inline, path), name);
    }

    private void addAlipay(Map<String, PaymentGateway> gateways, PaymentGatewayProperties properties) {
        PaymentGatewayProperties.Alipay config = properties.getAlipay();
        String privateKey = requiredKey(config.getPrivateKey(), config.getPrivateKeyPath(), "alipay.private-key");
        String publicKey = requiredKey(config.getPublicKey(), config.getPublicKeyPath(), "alipay.public-key");
        String charset = PaymentKeys.isNotBlank(config.getCharset()) ? config.getCharset() : "UTF-8";
        String signType = PaymentKeys.isNotBlank(config.getSignType()) ? config.getSignType() : "RSA2";
        com.alipay.api.AlipayClient client = new com.alipay.api.DefaultAlipayClient(
                config.getGateway(), config.getAppId(), privateKey, "json", charset, publicKey, signType);
        gateways.put(AlipayPaymentGateway.PROVIDER,
                new AlipayPaymentGateway(client, config.getAppId(), publicKey, charset, signType));
        log.info("支付渠道使用支付宝网关: {}", config.getGateway());
    }

    private void addWechat(Map<String, PaymentGateway> gateways, PaymentGatewayProperties properties) {
        PaymentGatewayProperties.Wechat config = properties.getWechat();
        String privateKey = requiredKey(config.getPrivateKey(), config.getPrivateKeyPath(), "wechat.private-key");
        String publicKey = requiredKey(config.getPublicKey(), config.getPublicKeyPath(), "wechat.public-key");
        String apiV3Key = requiredKey(config.getApiV3Key(), config.getApiV3KeyPath(), "wechat.api-v3-key");
        gateways.put(WechatPaymentGateway.PROVIDER, new WechatPaymentGateway(config,
                PaymentKeys.loadPrivateKey(privateKey), PaymentKeys.loadPublicKey(publicKey),
                PaymentKeys.loadAesKey(apiV3Key, 32)));
        log.info("支付渠道使用微信支付 H5 网关: {}", config.getGateway());
    }

    private void addDouyin(Map<String, PaymentGateway> gateways, PaymentGatewayProperties properties) {
        PaymentGatewayProperties.Douyin config = properties.getDouyin();
        String privateKey = requiredKey(config.getPrivateKey(), config.getPrivateKeyPath(), "douyin.private-key");
        String publicKey = requiredKey(config.getPublicKey(), config.getPublicKeyPath(), "douyin.public-key");
        String encryptKey = requiredKey(config.getEncryptKey(), config.getEncryptKeyPath(), "douyin.encrypt-key");
        gateways.put(DouyinPaymentGateway.PROVIDER, new DouyinPaymentGateway(config,
                PaymentKeys.loadPrivateKey(privateKey), PaymentKeys.loadPublicKey(publicKey),
                PaymentKeys.loadAesKey(encryptKey, 32)));
        log.info("支付渠道使用抖音支付 H5 网关: {}", config.getGateway());
    }
}
