package com.example.ecommerce.controller;

import com.example.ecommerce.dto.PaymentNotifyResult;
import com.example.ecommerce.payment.PaymentNotification;
import com.example.ecommerce.payment.PaymentUrlResolver;
import com.example.ecommerce.payment.PaymentUrls;
import com.example.ecommerce.service.PaymentService;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Enumeration;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 支付渠道回调入口：匿名可达，但必须通过验签/解密与参数校验。
 */
@RestController
@RequestMapping("/api/payment")
public class PaymentCallbackController {
    private final PaymentService paymentService;
    private final PaymentUrlResolver urlResolver;

    public PaymentCallbackController(PaymentService paymentService, PaymentUrlResolver urlResolver) {
        this.paymentService = paymentService;
        this.urlResolver = urlResolver;
    }

    @PostMapping(value = {"/notify", "/notify/mock"}, produces = MediaType.TEXT_PLAIN_VALUE)
    public ResponseEntity<String> notify(@RequestParam Map<String, String> params,
                                         HttpServletRequest request) {
        String uri = request.getRequestURI();
        String channel = uri != null && uri.endsWith("/notify/mock") ? "MOCK" : "ALIPAY";
        PaymentNotifyResult result = paymentService.handleNotification(
                PaymentNotification.form(channel, params));
        HttpStatus status = result.isRejected() ? HttpStatus.BAD_REQUEST : HttpStatus.OK;
        return ResponseEntity.status(status)
                .contentType(new MediaType(MediaType.TEXT_PLAIN, StandardCharsets.UTF_8))
                .body(result.getReply());
    }

    @PostMapping(value = {"/notify/wechat", "/notify/douyin"})
    public ResponseEntity<String> notifyJson(@RequestBody(required = false) String body,
                                               HttpServletRequest request) {
        // 映射路径未声明 {provider} 变量，需按实际请求 URI 判断渠道，避免 @PathVariable 绑定失败。
        String uri = request.getRequestURI();
        String provider = uri != null && uri.endsWith("/notify/wechat") ? "wechat" : "douyin";
        Map<String, String> headers = new LinkedHashMap<>();
        Enumeration<String> names = request.getHeaderNames();
        while (names != null && names.hasMoreElements()) {
            String name = names.nextElement();
            headers.put(name, request.getHeader(name));
        }
        PaymentNotifyResult result = paymentService.handleNotification(
                PaymentNotification.json(provider, body, headers));
        if (result.isRejected()) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body("{\"code\":\"FAIL\",\"message\":\"签名或通知校验失败\"}");
        }
        if (result.isRetryable()) {
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body("{\"code\":\"FAIL\",\"message\":\"通知暂时无法处理\"}");
        }
        if ("wechat".equalsIgnoreCase(provider)) {
            // 微信支付 V3 成功受理要求 HTTP 200 + {"code":"SUCCESS"}。
            return ResponseEntity.ok().contentType(MediaType.APPLICATION_JSON)
                    .body("{\"code\":\"SUCCESS\",\"message\":\"成功\"}");
        }
        // 抖音支付成功受理：200/204，无报文体。
        return ResponseEntity.status(HttpStatus.NO_CONTENT).build();
    }

    @GetMapping("/return")
    public void returnUrl(@RequestParam Map<String, String> params, HttpServletRequest request,
                          HttpServletResponse response) throws IOException {
        PaymentUrls urls = urlResolver.resolve(request);
        response.sendRedirect(paymentService.handleReturn(params, urls));
    }
}
