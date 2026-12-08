package com.example.ecommerce.payment;

import com.example.ecommerce.payment.PaymentGatewayProperties.Wechat;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.security.KeyPair;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class WechatPaymentGatewayTest {
    private final ObjectMapper objectMapper = new ObjectMapper();
    private KeyPair merchantKey;
    private KeyPair platformKey;
    private LocalV3Server server;
    private WechatPaymentGateway gateway;

    @BeforeEach
    void setUp() throws Exception {
        merchantKey = V3TestFixtures.rsaKeyPair();
        platformKey = V3TestFixtures.rsaKeyPair();
        server = new LocalV3Server(platformKey);
        Wechat config = new Wechat();
        config.setGateway(server.baseUrl());
        config.setAppId(V3TestFixtures.APP_ID);
        config.setMchId(V3TestFixtures.MCH_ID);
        config.setMerchantSerialNo(V3TestFixtures.MERCHANT_SERIAL);
        config.setPublicKeyId(V3TestFixtures.PLATFORM_SERIAL);
        config.setH5AppUrl("https://shop.example.com");
        gateway = new WechatPaymentGateway(config, merchantKey.getPrivate(), platformKey.getPublic(),
                V3TestFixtures.AES_KEY);
    }

    @AfterEach
    void tearDown() {
        server.close();
    }

    @Test
    void h5LaunchSendsSignedRequestAndParsesUrl() throws Exception {
        server.handler = request -> new LocalV3Server.Response(200, "{\"h5_url\":\"https://wx.example.com/pay?prepay=abc\"}");
        PaymentLaunchCommand command = command("PAY_TEST_000001", "7999.00");

        PaymentLaunchResult result = gateway.launch(command);

        assertThat(result.getPayUrl()).contains("https://wx.example.com/pay?prepay=abc")
                .contains("redirect_url=");
        LocalV3Server.RecordedRequest request = server.requests.get(0);
        assertThat(request.method).isEqualTo("POST");
        assertThat(request.path).isEqualTo("/v3/pay/transactions/h5");
        assertThat(request.authorization).startsWith("WECHATPAY2-SHA256-RSA2048")
                .contains("mchid=\"" + V3TestFixtures.MCH_ID + "\"")
                .contains("serial_no=\"" + V3TestFixtures.MERCHANT_SERIAL + "\"");
        JsonNode body = objectMapper.readTree(request.body);
        assertThat(body.path("appid").asText()).isEqualTo(V3TestFixtures.APP_ID);
        assertThat(body.path("out_trade_no").asText()).isEqualTo("PAY_TEST_000001");
        assertThat(body.path("amount").path("total").asLong()).isEqualTo(799900);
        assertThat(body.path("scene_info").path("payer_client_ip").asText()).isEqualTo("127.0.0.1");
        assertThat(body.path("scene_info").path("h5_info").path("type").asText()).isEqualTo("Wap");
        assertThat(body.path("notify_url").asText()).isEqualTo("https://shop.example.com/ecommerce/api/payment/notify/wechat");
        assertThat(body.path("time_expire").asText()).isNotBlank();
    }

    @Test
    void queryRefundAndMappingUseExactFenAmounts() {
        server.handler = request -> {
            if (request.path.contains("/refund/domestic/refunds/")) {
                return new LocalV3Server.Response(200,
                        "{\"status\":\"SUCCESS\",\"refund_id\":\"500001\","
                                + "\"amount\":{\"refund\":10000}}");
            }
            return new LocalV3Server.Response(200,
                    "{\"transaction_id\":\"420001\",\"trade_state\":\"SUCCESS\","
                            + "\"out_trade_no\":\"PAY_TEST_000001\",\"appid\":\"wx_test_app_0001\","
                            + "\"mchid\":\"1900000001\",\"amount\":{\"total\":799900}}");
        };

        PaymentQueryResult query = gateway.query("PAY_TEST_000001");
        assertThat(query.getTradeStatus()).isEqualTo("SUCCESS");
        assertThat(query.getTotalAmount()).isEqualTo("7999.00");
        assertThat(query.getPaymentNo()).isEqualTo("PAY_TEST_000001");

        RefundResult refund = gateway.refund(new RefundCommand("PAY_TEST_000001", "420001",
                "REF_TEST_000001", new BigDecimal("100.00"), new BigDecimal("7999.00"), "部分退款"));
        assertThat(refund.isUnknown()).isTrue();
        JsonNode refundBody;
        try {
            refundBody = objectMapper.readTree(server.requests.get(1).body);
        } catch (Exception ex) {
            throw new AssertionError(ex);
        }
        assertThat(refundBody.path("out_refund_no").asText()).isEqualTo("REF_TEST_000001");
        assertThat(refundBody.path("amount").path("refund").asLong()).isEqualTo(10000);
        assertThat(refundBody.path("amount").path("total").asLong()).isEqualTo(799900);

        RefundQueryResult refundQuery = gateway.queryRefund("PAY_TEST_000001", "REF_TEST_000001");
        assertThat(refundQuery.isRefundSuccess()).isTrue();
        assertThat(refundQuery.getRefundAmount()).isEqualTo("100.00");
    }

    @Test
    void paymentNotificationVerifiesDecryptsAndMapsIdentity() throws Exception {
        Map<String, Object> data = V3TestFixtures.paymentData("PAY_TEST_000001", 799900, "SUCCESS");
        V3TestFixtures.SignedNotification signed = V3TestFixtures.signedNotification(
                platformKey, "Wechatpay", "TRANSACTION.SUCCESS", "transaction", data);

        ChannelNotification event = gateway.parseNotification(PaymentNotification.json(
                "WECHAT", signed.body, signed.headers));

        assertThat(event.getType()).isEqualTo(ChannelNotification.Type.PAYMENT);
        assertThat(event.getPaymentNo()).isEqualTo("PAY_TEST_000001");
        assertThat(event.getTotalAmount()).isEqualTo("7999.00");
        assertThat(event.getAppId()).isEqualTo(V3TestFixtures.APP_ID);
        assertThat(event.getMchId()).isEqualTo(V3TestFixtures.MCH_ID);
    }

    @Test
    void refundNotificationIsSeparatedFromPaymentEvents() throws Exception {
        Map<String, Object> data = V3TestFixtures.refundData("PAY_TEST_000001", "REF_TEST_000001",
                10000, "SUCCESS");
        V3TestFixtures.SignedNotification signed = V3TestFixtures.signedNotification(
                platformKey, "Wechatpay", "REFUND.SUCCESS", "refund", data);

        ChannelNotification event = gateway.parseNotification(PaymentNotification.json(
                "WECHAT", signed.body, signed.headers));

        assertThat(event.getType()).isEqualTo(ChannelNotification.Type.REFUND);
        assertThat(event.getRefundNo()).isEqualTo("REF_TEST_000001");
        assertThat(event.getRefundAmount()).isEqualTo("100.00");
    }

    @Test
    void tamperedNotificationIsRejected() throws Exception {
        Map<String, Object> data = V3TestFixtures.paymentData("PAY_TEST_000001", 1, "SUCCESS");
        V3TestFixtures.SignedNotification signed = V3TestFixtures.signedNotification(
                platformKey, "Wechatpay", "TRANSACTION.SUCCESS", "transaction", data);

        assertThatThrownBy(() -> gateway.parseNotification(PaymentNotification.json(
                "WECHAT", signed.body.replace("TRANSACTION.SUCCESS", "TRANSACTION.FAILED"),
                signed.headers))).isInstanceOf(NotificationParseException.class);
    }

    @Test
    void wrongPlatformSerialIsRejectedBeforeDecryption() throws Exception {
        Map<String, Object> data = V3TestFixtures.paymentData("PAY_TEST_000001", 799900, "SUCCESS");
        V3TestFixtures.SignedNotification signed = V3TestFixtures.signedNotification(
                platformKey, "Wechatpay", "TRANSACTION.SUCCESS", "transaction", data);
        signed.headers.put("Wechatpay-Serial", "WRONG_SERIAL");

        assertThatThrownBy(() -> gateway.parseNotification(PaymentNotification.json(
                "WECHAT", signed.body, signed.headers)))
                .isInstanceOf(NotificationParseException.class)
                .hasMessageContaining("序列号");
    }

    private PaymentLaunchCommand command(String paymentNo, String amount) {
        return new PaymentLaunchCommand(1L, "ORDER_TEST_0001", paymentNo, new BigDecimal(amount),
                "测试订单", "https://shop.example.com/ecommerce/api/payment/notify/wechat",
                "https://shop.example.com/ecommerce/api/payment/return?paymentNo=" + paymentNo,
                "/ecommerce", 30, "csrf", "127.0.0.1", "电商商城", "https://shop.example.com");
    }
}
