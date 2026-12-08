package com.example.ecommerce.payment;

import com.example.ecommerce.payment.PaymentGatewayProperties.Douyin;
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

class DouyinPaymentGatewayTest {
    private final ObjectMapper objectMapper = new ObjectMapper();
    private KeyPair merchantKey;
    private KeyPair platformKey;
    private LocalV3Server server;
    private DouyinPaymentGateway gateway;

    @BeforeEach
    void setUp() throws Exception {
        merchantKey = V3TestFixtures.rsaKeyPair();
        platformKey = V3TestFixtures.rsaKeyPair();
        server = new LocalV3Server(platformKey);
        Douyin config = new Douyin();
        config.setGateway(server.baseUrl());
        config.setAppId(V3TestFixtures.APP_ID);
        config.setMchId(V3TestFixtures.MCH_ID);
        config.setMerchantSerialNo(V3TestFixtures.MERCHANT_SERIAL);
        config.setPlatformSerialNo(V3TestFixtures.PLATFORM_SERIAL);
        config.setH5AppUrl("https://shop.example.com");
        gateway = new DouyinPaymentGateway(config, merchantKey.getPrivate(), platformKey.getPublic(),
                V3TestFixtures.AES_KEY);
    }

    @AfterEach
    void tearDown() {
        server.close();
    }

    @Test
    void h5LaunchUsesDouyinSignedRequestAndParsesH5Url() throws Exception {
        server.handler = request -> new LocalV3Server.Response(200,
                "{\"h5_url\":\"https://cashier.example.com/pay?prepay_id=dy001\"}");

        PaymentLaunchResult result = gateway.launch(command());

        assertThat(result.getPayUrl()).contains("prepay_id=dy001").contains("return_url=");
        LocalV3Server.RecordedRequest request = server.requests.get(0);
        assertThat(request.method).isEqualTo("POST");
        assertThat(request.path).isEqualTo("/v1/trade/transactions/h5");
        assertThat(request.authorization).startsWith("DouyinPay-RSA mchid=")
                .contains("serial_no=\"" + V3TestFixtures.MERCHANT_SERIAL + "\"");
        JsonNode body = objectMapper.readTree(request.body);
        assertThat(body.path("appid").asText()).isEqualTo(V3TestFixtures.APP_ID);
        assertThat(body.path("mchid").asText()).isEqualTo(V3TestFixtures.MCH_ID);
        assertThat(body.path("amount").path("total").asLong()).isEqualTo(799900);
        assertThat(body.path("scene_info").path("h5_info").path("type").asText()).isEqualTo("Wap");
    }

    @Test
    void queryTreatsOrderNotExistAsNotPay() {
        server.handler = request -> new LocalV3Server.Response(404,
                "{\"code\":\"ORDER_NOT_EXIST\",\"message\":\"订单不存在\"}");

        PaymentQueryResult result = gateway.query("PAY_NOT_CREATED");

        assertThat(result.getTradeStatus()).isEqualTo("NOTPAY");
        assertThat(result.getTradeNo()).isNull();
        assertThat(result.getTotalAmount()).isNull();
    }

    @Test
    void queryRefundAndStatusMappingKeepProcessingUnknown() {
        server.handler = request -> {
            if (request.path.contains("/refund/domestic/refunds/")) {
                return new LocalV3Server.Response(200,
                        "{\"status\":\"PROCESSING\",\"refund_id\":\"500002\","
                                + "\"amount\":{\"refund\":10000}}");
            }
            if (request.path.contains("/refund/domestic/refunds")) {
                return new LocalV3Server.Response(200,
                        "{\"status\":\"PROCESSING\",\"refund_id\":\"500002\"}");
            }
            return new LocalV3Server.Response(200,
                    "{\"transaction_id\":\"210001\",\"trade_state\":\"SUCCESS\","
                            + "\"out_trade_no\":\"PAY_DY_000001\",\"appid\":\"wx_test_app_0001\","
                            + "\"mchid\":\"1900000001\",\"amount\":{\"total\":799900}}");
        };

        assertThat(gateway.query("PAY_DY_000001").getTotalAmount()).isEqualTo("7999.00");
        RefundResult refund = gateway.refund(new RefundCommand("PAY_DY_000001", "210001",
                "REF_DY_000001", new BigDecimal("100.00"), new BigDecimal("7999.00"), "部分退款"));
        assertThat(refund.isUnknown()).isTrue();
        RefundQueryResult query = gateway.queryRefund("PAY_DY_000001", "REF_DY_000001");
        assertThat(query.isRequestSuccess()).isTrue();
        assertThat(query.isRefundSuccess()).isFalse();
        assertThat(query.getRefundAmount()).isEqualTo("100.00");
    }

    @Test
    void paymentAndRefundNotificationsAreDecryptedAndRouted() throws Exception {
        Map<String, Object> payment = V3TestFixtures.paymentData("PAY_DY_000001", 799900, "SUCCESS");
        V3TestFixtures.SignedNotification signedPayment = V3TestFixtures.signedNotification(
                platformKey, "Douyinpay", "TRANSACTION.SUCCESS", "transaction", payment);
        ChannelNotification paymentEvent = gateway.parseNotification(PaymentNotification.json(
                "DOUYIN", signedPayment.body, signedPayment.headers));
        assertThat(paymentEvent.getType()).isEqualTo(ChannelNotification.Type.PAYMENT);
        assertThat(paymentEvent.getTotalAmount()).isEqualTo("7999.00");

        Map<String, Object> refund = V3TestFixtures.refundData("PAY_DY_000001", "REF_DY_000001",
                799900, "SUCCESS");
        V3TestFixtures.SignedNotification signedRefund = V3TestFixtures.signedNotification(
                platformKey, "Douyinpay", "REFUND.SUCCESS", "refund", refund);
        ChannelNotification refundEvent = gateway.parseNotification(PaymentNotification.json(
                "DOUYIN", signedRefund.body, signedRefund.headers));
        assertThat(refundEvent.getType()).isEqualTo(ChannelNotification.Type.REFUND);
        assertThat(refundEvent.getRefundNo()).isEqualTo("REF_DY_000001");
        assertThat(refundEvent.getRefundAmount()).isEqualTo("7999.00");
    }

    @Test
    void invalidSignatureAndCiphertextAreRejected() throws Exception {
        Map<String, Object> data = V3TestFixtures.paymentData("PAY_DY_000001", 799900, "SUCCESS");
        V3TestFixtures.SignedNotification signed = V3TestFixtures.signedNotification(
                platformKey, "Douyinpay", "TRANSACTION.SUCCESS", "transaction", data);
        signed.headers.put("Douyinpay-Signature", "not-a-valid-signature");

        assertThatThrownBy(() -> gateway.parseNotification(PaymentNotification.json(
                "DOUYIN", signed.body, signed.headers)))
                .isInstanceOf(NotificationParseException.class);
    }

    private PaymentLaunchCommand command() {
        return new PaymentLaunchCommand(1L, "ORDER_DY_0001", "PAY_DY_000001", new BigDecimal("7999.00"),
                "测试订单", "https://shop.example.com/ecommerce/api/payment/notify/douyin",
                "https://shop.example.com/ecommerce/api/payment/return?paymentNo=PAY_DY_000001",
                "/ecommerce", 30, "csrf", "127.0.0.1", "电商商城", "https://shop.example.com");
    }
}
