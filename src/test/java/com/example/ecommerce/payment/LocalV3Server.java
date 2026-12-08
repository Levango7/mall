package com.example.ecommerce.payment;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.security.KeyPair;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Function;

/** 本地 V3 假网关：记录请求并使用测试平台私钥签名响应。 */
final class LocalV3Server implements AutoCloseable {
    final HttpServer server;
    final KeyPair platformKey;
    final List<RecordedRequest> requests = new ArrayList<>();
    volatile Function<RecordedRequest, Response> handler;

    LocalV3Server(KeyPair platformKey) throws IOException {
        this.platformKey = platformKey;
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", this::handle);
        server.start();
    }

    String baseUrl() {
        return "http://127.0.0.1:" + server.getAddress().getPort();
    }

    private void handle(HttpExchange exchange) throws IOException {
        java.io.ByteArrayOutputStream output = new java.io.ByteArrayOutputStream();
        byte[] buffer = new byte[4096];
        int read;
        while ((read = exchange.getRequestBody().read(buffer)) >= 0) {
            output.write(buffer, 0, read);
        }
        String body = new String(output.toByteArray(), StandardCharsets.UTF_8);
        RecordedRequest request = new RecordedRequest(exchange.getRequestMethod(),
                exchange.getRequestURI().getPath(), exchange.getRequestURI().getQuery(),
                body, exchange.getRequestHeaders().getFirst("Authorization"));
        requests.add(request);
        Response response = handler == null ? new Response(200, "{}") : handler.apply(request);
        byte[] bytes = response.body.getBytes(StandardCharsets.UTF_8);
        String timestamp = String.valueOf(System.currentTimeMillis() / 1000L);
        String nonce = UUID.randomUUID().toString().replace("-", "");
        String signature = V3Crypto.sign(platformKey.getPrivate(),
                timestamp + "\n" + nonce + "\n" + response.body + "\n");
        String prefix = request.authorization != null && request.authorization.startsWith("WECHAT")
                ? "Wechatpay" : "Douyinpay";
        exchange.getResponseHeaders().add(prefix + "-Timestamp", timestamp);
        exchange.getResponseHeaders().add(prefix + "-Nonce", nonce);
        exchange.getResponseHeaders().add(prefix + "-Signature", signature);
        exchange.getResponseHeaders().add(prefix + "-Serial", V3TestFixtures.PLATFORM_SERIAL);
        exchange.getResponseHeaders().add("Content-Type", "application/json");
        exchange.sendResponseHeaders(response.status, bytes.length);
        exchange.getResponseBody().write(bytes);
        exchange.close();
    }

    @Override
    public void close() {
        server.stop(0);
    }

    static final class RecordedRequest {
        final String method;
        final String path;
        final String query;
        final String body;
        final String authorization;

        RecordedRequest(String method, String path, String query, String body, String authorization) {
            this.method = method;
            this.path = path;
            this.query = query;
            this.body = body;
            this.authorization = authorization;
        }
    }

    static final class Response {
        final int status;
        final String body;

        Response(int status, String body) {
            this.status = status;
            this.body = body;
        }
    }
}
