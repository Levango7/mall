package com.example.ecommerce.payment;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "app.payment")
public class PaymentGatewayProperties {
    /** auto | alipay | wechat | douyin | mock；也可用逗号分隔显式启用多个渠道 */
    private String provider = "auto";
    /** 可选默认渠道；为空时显式列表取第一个，auto 优先支付宝 */
    private String defaultProvider = "";
    private String notifyUrl = "";
    private String returnUrl = "";
    private int expireMinutes = 30;
    private final Alipay alipay = new Alipay();
    private final Wechat wechat = new Wechat();
    private final Douyin douyin = new Douyin();
    private final Mock mock = new Mock();

    public String getProvider() { return provider; }
    public void setProvider(String provider) { this.provider = provider; }

    public String getDefaultProvider() { return defaultProvider; }
    public void setDefaultProvider(String defaultProvider) { this.defaultProvider = defaultProvider; }

    public String getNotifyUrl() { return notifyUrl; }
    public void setNotifyUrl(String notifyUrl) { this.notifyUrl = notifyUrl; }

    public String getReturnUrl() { return returnUrl; }
    public void setReturnUrl(String returnUrl) { this.returnUrl = returnUrl; }

    public int getExpireMinutes() { return expireMinutes; }
    public void setExpireMinutes(int expireMinutes) { this.expireMinutes = expireMinutes; }

    public Alipay getAlipay() { return alipay; }
    public Wechat getWechat() { return wechat; }
    public Douyin getDouyin() { return douyin; }
    public Mock getMock() { return mock; }

    /** 商户私钥、平台公钥/证书等公共配置；密钥只允许来自环境变量或仓库外文件。 */
    public static class Channel {
        private String gateway;
        private String appId;
        private String privateKey;
        private String privateKeyPath;
        private String publicKey;
        private String publicKeyPath;
        private String notifyUrl = "";
        private String returnUrl = "";

        public String getGateway() { return gateway; }
        public void setGateway(String gateway) { this.gateway = gateway; }

        public String getAppId() { return appId; }
        public void setAppId(String appId) { this.appId = appId; }

        public String getPrivateKey() { return privateKey; }
        public void setPrivateKey(String privateKey) { this.privateKey = privateKey; }

        public String getPrivateKeyPath() { return privateKeyPath; }
        public void setPrivateKeyPath(String privateKeyPath) { this.privateKeyPath = privateKeyPath; }

        public String getPublicKey() { return publicKey; }
        public void setPublicKey(String publicKey) { this.publicKey = publicKey; }

        public String getPublicKeyPath() { return publicKeyPath; }
        public void setPublicKeyPath(String publicKeyPath) { this.publicKeyPath = publicKeyPath; }

        public String getNotifyUrl() { return notifyUrl; }
        public void setNotifyUrl(String notifyUrl) { this.notifyUrl = notifyUrl; }

        public String getReturnUrl() { return returnUrl; }
        public void setReturnUrl(String returnUrl) { this.returnUrl = returnUrl; }
    }

    public static class Alipay extends Channel {
        private String signType = "RSA2";
        private String charset = "UTF-8";

        public Alipay() {
            setGateway("https://openapi-sandbox.dl.alipaydev.com/gateway.do");
        }

        public String getSignType() { return signType; }
        public void setSignType(String signType) { this.signType = signType; }

        public String getCharset() { return charset; }
        public void setCharset(String charset) { this.charset = charset; }
    }

    public static class Wechat extends Channel {
        private String mchId;
        /** 商户 API 证书序列号，用于请求 Authorization 的 serial_no。 */
        private String merchantSerialNo;
        /** 微信支付公钥 ID；与 platformSerialNo 至少配置一项。 */
        private String publicKeyId;
        /** 微信支付平台证书序列号；使用平台证书验签时配置。 */
        private String platformSerialNo;
        /** APIv3 密钥，仅用于回调解密。 */
        private String apiV3Key;
        private String apiV3KeyPath;
        private String h5Type = "Wap";
        private String h5AppName = "电商商城";
        private String h5AppUrl = "";

        public Wechat() {
            setGateway("https://api.mch.weixin.qq.com");
        }

        public String getMchId() { return mchId; }
        public void setMchId(String mchId) { this.mchId = mchId; }

        public String getMerchantSerialNo() { return merchantSerialNo; }
        public void setMerchantSerialNo(String merchantSerialNo) { this.merchantSerialNo = merchantSerialNo; }

        public String getPublicKeyId() { return publicKeyId; }
        public void setPublicKeyId(String publicKeyId) { this.publicKeyId = publicKeyId; }

        public String getPlatformSerialNo() { return platformSerialNo; }
        public void setPlatformSerialNo(String platformSerialNo) { this.platformSerialNo = platformSerialNo; }

        public String getApiV3Key() { return apiV3Key; }
        public void setApiV3Key(String apiV3Key) { this.apiV3Key = apiV3Key; }

        public String getApiV3KeyPath() { return apiV3KeyPath; }
        public void setApiV3KeyPath(String apiV3KeyPath) { this.apiV3KeyPath = apiV3KeyPath; }

        public String getH5Type() { return h5Type; }
        public void setH5Type(String h5Type) { this.h5Type = h5Type; }

        public String getH5AppName() { return h5AppName; }
        public void setH5AppName(String h5AppName) { this.h5AppName = h5AppName; }

        public String getH5AppUrl() { return h5AppUrl; }
        public void setH5AppUrl(String h5AppUrl) { this.h5AppUrl = h5AppUrl; }
    }

    public static class Douyin extends Channel {
        private String mchId;
        private String merchantSerialNo;
        /** 抖音支付平台证书序列号或平台公钥 ID，用于校验应答/通知来源。 */
        private String platformSerialNo;
        /** 接口加密密钥，用于通知 AES-256-GCM 解密。 */
        private String encryptKey;
        private String encryptKeyPath;
        private String h5Type = "Wap";
        private String h5AppName = "电商商城";
        private String h5AppUrl = "";

        public Douyin() {
            setGateway("https://api.douyinpay.com");
        }

        public String getMchId() { return mchId; }
        public void setMchId(String mchId) { this.mchId = mchId; }

        public String getMerchantSerialNo() { return merchantSerialNo; }
        public void setMerchantSerialNo(String merchantSerialNo) { this.merchantSerialNo = merchantSerialNo; }

        public String getPlatformSerialNo() { return platformSerialNo; }
        public void setPlatformSerialNo(String platformSerialNo) { this.platformSerialNo = platformSerialNo; }

        public String getEncryptKey() { return encryptKey; }
        public void setEncryptKey(String encryptKey) { this.encryptKey = encryptKey; }

        public String getEncryptKeyPath() { return encryptKeyPath; }
        public void setEncryptKeyPath(String encryptKeyPath) { this.encryptKeyPath = encryptKeyPath; }

        public String getH5Type() { return h5Type; }
        public void setH5Type(String h5Type) { this.h5Type = h5Type; }

        public String getH5AppName() { return h5AppName; }
        public void setH5AppName(String h5AppName) { this.h5AppName = h5AppName; }

        public String getH5AppUrl() { return h5AppUrl; }
        public void setH5AppUrl(String h5AppUrl) { this.h5AppUrl = h5AppUrl; }
    }

    public static class Mock {
        /** http | inprocess */
        private String notifyMode = "http";

        public String getNotifyMode() { return notifyMode; }
        public void setNotifyMode(String notifyMode) { this.notifyMode = notifyMode; }
    }
}
