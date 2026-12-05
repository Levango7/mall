package com.example.ecommerce.payment;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "app.payment")
public class PaymentGatewayProperties {
    /** auto | alipay | mock */
    private String provider = "auto";
    private String notifyUrl = "";
    private String returnUrl = "";
    private int expireMinutes = 30;
    private final Alipay alipay = new Alipay();
    private final Mock mock = new Mock();

    public String getProvider() { return provider; }
    public void setProvider(String provider) { this.provider = provider; }

    public String getNotifyUrl() { return notifyUrl; }
    public void setNotifyUrl(String notifyUrl) { this.notifyUrl = notifyUrl; }

    public String getReturnUrl() { return returnUrl; }
    public void setReturnUrl(String returnUrl) { this.returnUrl = returnUrl; }

    public int getExpireMinutes() { return expireMinutes; }
    public void setExpireMinutes(int expireMinutes) { this.expireMinutes = expireMinutes; }

    public Alipay getAlipay() { return alipay; }

    public Mock getMock() { return mock; }

    public static class Alipay {
        private String gateway;
        private String appId;
        private String privateKey;
        private String privateKeyPath;
        private String publicKey;
        private String publicKeyPath;
        private String signType = "RSA2";
        private String charset = "UTF-8";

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

        public String getSignType() { return signType; }
        public void setSignType(String signType) { this.signType = signType; }

        public String getCharset() { return charset; }
        public void setCharset(String charset) { this.charset = charset; }
    }

    public static class Mock {
        /** http | inprocess */
        private String notifyMode = "http";

        public String getNotifyMode() { return notifyMode; }
        public void setNotifyMode(String notifyMode) { this.notifyMode = notifyMode; }
    }
}
