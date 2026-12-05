package com.example.ecommerce.controller;

import com.example.ecommerce.dto.PaymentNotifyResult;
import com.example.ecommerce.payment.PaymentUrlResolver;
import com.example.ecommerce.payment.PaymentUrls;
import com.example.ecommerce.service.PaymentService;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Map;

/**
 * 支付渠道回调入口：匿名可达，但必须通过验签与参数校验。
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

    @PostMapping(value = "/notify", produces = MediaType.TEXT_PLAIN_VALUE)
    public ResponseEntity<String> notify(@RequestParam Map<String, String> params) {
        PaymentNotifyResult result = paymentService.handleNotify(params);
        HttpStatus status = result.isRejected() ? HttpStatus.BAD_REQUEST : HttpStatus.OK;
        return ResponseEntity.status(status)
                .contentType(new MediaType(MediaType.TEXT_PLAIN, StandardCharsets.UTF_8))
                .body(result.getReply());
    }

    @GetMapping("/return")
    public void returnUrl(@RequestParam Map<String, String> params, HttpServletRequest request,
                          HttpServletResponse response) throws IOException {
        PaymentUrls urls = urlResolver.resolve(request);
        response.sendRedirect(paymentService.handleReturn(params, urls));
    }
}
