package com.example.ecommerce.payment;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.PrivateKey;
import java.security.PublicKey;
import java.util.UUID;

/**
 * 可指向本地假服务的 V3 HTTP 传输。请求签名与应答验签均使用原始报文。
 */
public class V3HttpTransport {
    private static final int CONNECT_TIMEOUT_MS = 5000;
    private static final int READ_TIMEOUT_MS = 15000;

    private final String baseUrl;
    private final String mchId;
    private final String merchantSerialNo;
    private final PrivateKey privateKey;
    private final PublicKey publicKey;
    private final String authScheme;
    private final String expectedPlatformSerial;
    private final ObjectMapper objectMapper = new ObjectMapper();

    public V3HttpTransport(String baseUrl, String mchId, String merchantSerialNo,
                           PrivateKey privateKey, PublicKey publicKey, String authScheme,
                           String expectedPlatformSerial) {
        this.baseUrl = trimTrailingSlash(baseUrl);
        this.mchId = mchId;
        this.merchantSerialNo = merchantSerialNo;
        this.privateKey = privateKey;
        this.publicKey = publicKey;
        this.authScheme = authScheme;
        this.expectedPlatformSerial = expectedPlatformSerial;
    }

    public JsonNode post(String path, Object body) {
        String json;
        try {
            json = objectMapper.writeValueAsString(body);
        } catch (JacksonException ex) {
            throw new ChannelHttpException("序列化支付请求失败", ex);
        }
        return execute("POST", path, json);
    }

    public JsonNode get(String path) {
        return execute("GET", path, "");
    }

    private JsonNode execute(String method, String path, String body) {
        String timestamp = String.valueOf(System.currentTimeMillis() / 1000L);
        String nonce = UUID.randomUUID().toString().replace("-", "");
        String message = method + "\n" + path + "\n" + timestamp + "\n" + nonce + "\n" + body + "\n";
        String signature = V3Crypto.sign(privateKey, message);
        String authorization;
        if ("WECHATPAY2-SHA256-RSA2048".equals(authScheme)) {
            authorization = "WECHATPAY2-SHA256-RSA2048 mchid=\"" + mchId + "\","
                    + "nonce_str=\"" + nonce + "\",timestamp=\"" + timestamp + "\","
                    + "serial_no=\"" + merchantSerialNo + "\",signature=\"" + signature + "\"";
        } else {
            authorization = "mchid=\"" + mchId + "\","
                    + "nonce_str=\"" + nonce + "\",timestamp=\"" + timestamp + "\","
                    + "serial_no=\"" + merchantSerialNo + "\",signature=\"" + signature + "\"";
        }

        HttpURLConnection connection = null;
        try {
            connection = (HttpURLConnection) new URL(baseUrl + path).openConnection();
            connection.setRequestMethod(method);
            connection.setConnectTimeout(CONNECT_TIMEOUT_MS);
            connection.setReadTimeout(READ_TIMEOUT_MS);
            connection.setDoOutput("POST".equals(method));
            connection.setRequestProperty("Accept", "application/json");
            connection.setRequestProperty("Content-Type", "application/json; charset=UTF-8");
            connection.setRequestProperty("Authorization", authScheme.startsWith("WECHAT")
                    ? authorization : "DouyinPay-RSA " + authorization);
            if ("POST".equals(method)) {
                byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
                connection.setFixedLengthStreamingMode(bytes.length);
                try (OutputStream output = connection.getOutputStream()) {
                    output.write(bytes);
                }
            }
            int status = connection.getResponseCode();
            InputStream stream = status >= 400 ? connection.getErrorStream() : connection.getInputStream();
            String responseBody = readAll(stream);
            verifyResponse(connection, responseBody);
            JsonNode json = responseBody.isEmpty() ? objectMapper.createObjectNode()
                    : objectMapper.readTree(responseBody);
            if (status < 200 || status >= 300) {
                String code = text(json, "code");
                String messageText = text(json, "message");
                throw new ChannelApiException(status, code, messageText, true);
            }
            return json;
        } catch (ChannelApiException ex) {
            throw ex;
        } catch (IOException ex) {
            throw new ChannelHttpException("支付渠道 HTTP 调用失败: " + method + " " + path, ex);
        } finally {
            if (connection != null) {
                connection.disconnect();
            }
        }
    }

    private void verifyResponse(HttpURLConnection connection, String body) {
        String timestamp = header(connection, "Wechatpay-Timestamp", "Douyinpay-Timestamp");
        String nonce = header(connection, "Wechatpay-Nonce", "Douyinpay-Nonce");
        String signature = header(connection, "Wechatpay-Signature", "Douyinpay-Signature");
        String serial = header(connection, "Wechatpay-Serial", "Douyinpay-Serial");
        if (timestamp == null || nonce == null || signature == null) {
            throw new ChannelHttpException("渠道应答缺少签名头", null);
        }
        if (PaymentKeys.isNotBlank(expectedPlatformSerial)
                && !expectedPlatformSerial.equalsIgnoreCase(serial)) {
            throw new ChannelHttpException("渠道应答证书序列号不匹配", null);
        }
        if (!V3Crypto.timestampFresh(timestamp)) {
            throw new ChannelHttpException("渠道应答时间戳超出允许范围", null);
        }
        String message = timestamp + "\n" + nonce + "\n" + body + "\n";
        if (!V3Crypto.verify(publicKey, message, signature)) {
            throw new ChannelHttpException("渠道应答验签失败", null);
        }
        if (merchantSerialNo != null && "DOUYIN".equals(authScheme) && serial == null) {
            throw new ChannelHttpException("抖音应答缺少平台证书序列号", null);
        }
    }

    private String header(HttpURLConnection connection, String first, String second) {
        String value = connection.getHeaderField(first);
        return value == null ? connection.getHeaderField(second) : value;
    }

    private String readAll(InputStream stream) throws IOException {
        if (stream == null) {
            return "";
        }
        try (InputStream input = stream; java.io.ByteArrayOutputStream output = new java.io.ByteArrayOutputStream()) {
            byte[] buffer = new byte[4096];
            int count;
            while ((count = input.read(buffer)) >= 0) {
                output.write(buffer, 0, count);
            }
            return new String(output.toByteArray(), StandardCharsets.UTF_8);
        }
    }

    private String text(JsonNode node, String field) {
        return node != null && node.has(field) && !node.get(field).isNull()
                ? node.get(field).asText() : null;
    }

    private static String trimTrailingSlash(String value) {
        if (value == null || value.trim().isEmpty()) {
            throw new IllegalArgumentException("支付网关地址不能为空");
        }
        String result = value.trim();
        while (result.endsWith("/")) {
            result = result.substring(0, result.length() - 1);
        }
        return result;
    }
}
