package com.example.ecommerce.controller;

import com.example.ecommerce.common.ApiResponse;
import com.example.ecommerce.common.CurrentUser;
import com.example.ecommerce.dto.PaymentCreateRequest;
import com.example.ecommerce.dto.PaymentView;
import com.example.ecommerce.entity.User;
import com.example.ecommerce.payment.PaymentGatewayRegistry;
import com.example.ecommerce.payment.PaymentUrlResolver;
import com.example.ecommerce.payment.PaymentUrls;
import com.example.ecommerce.security.CsrfTokenRepository;
import com.example.ecommerce.service.PaymentService;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;
import java.nio.charset.StandardCharsets;
import java.util.List;

@RestController
@RequestMapping("/api/payment")
public class PaymentController {
    private final PaymentService paymentService;
    private final PaymentUrlResolver urlResolver;
    private final CsrfTokenRepository csrfTokenRepository;
    private final PaymentGatewayRegistry gatewayRegistry;

    public PaymentController(PaymentService paymentService, PaymentUrlResolver urlResolver,
                             CsrfTokenRepository csrfTokenRepository,
                             PaymentGatewayRegistry gatewayRegistry) {
        this.paymentService = paymentService;
        this.urlResolver = urlResolver;
        this.csrfTokenRepository = csrfTokenRepository;
        this.gatewayRegistry = gatewayRegistry;
    }

    @GetMapping("/channels")
    public ApiResponse<List<PaymentGatewayRegistry.ChannelView>> channels() {
        return ApiResponse.success(gatewayRegistry.channelViews());
    }

    @PostMapping("/create")
    public ApiResponse<PaymentView> create(@Valid @RequestBody PaymentCreateRequest request,
                                           HttpSession session, HttpServletRequest servletRequest) {
        User user = CurrentUser.get(session);
        PaymentUrls urls = urlResolver.resolve(servletRequest, request.getProvider());
        return ApiResponse.success(paymentService.create(user.getId(), request, urls));
    }

    @GetMapping(value = "/cashier/{paymentNo}", produces = MediaType.TEXT_HTML_VALUE)
    public ResponseEntity<String> cashier(@PathVariable String paymentNo, HttpSession session,
                                          HttpServletRequest servletRequest) {
        User user = CurrentUser.get(session);
        PaymentView payment = paymentService.detail(user.getId(), false, paymentNo);
        PaymentUrls urls = urlResolver.resolve(servletRequest, payment.getProvider());
        String html = paymentService.cashierHtml(user.getId(), paymentNo, urls,
                csrfTokenRepository.getOrCreate(session));
        if (html.startsWith("REDIRECT:")) {
            return ResponseEntity.status(HttpStatus.FOUND)
                    .location(java.net.URI.create(html.substring("REDIRECT:".length())))
                    .build();
        }
        return ResponseEntity.ok()
                .contentType(new MediaType(MediaType.TEXT_HTML, StandardCharsets.UTF_8))
                .body(html);
    }

    @GetMapping("/detail")
    public ApiResponse<PaymentView> detail(@RequestParam String paymentNo, HttpSession session) {
        User user = CurrentUser.get(session);
        return ApiResponse.success(paymentService.detail(user.getId(), isAdmin(user), paymentNo));
    }

    @PostMapping("/sync")
    public ApiResponse<PaymentView> sync(@RequestParam String paymentNo, HttpSession session) {
        User user = CurrentUser.get(session);
        return ApiResponse.success(paymentService.sync(user.getId(), isAdmin(user), paymentNo));
    }

    @PostMapping("/mock/confirm")
    public ApiResponse<Void> mockConfirm(@RequestParam String paymentNo, HttpSession session,
                                         HttpServletRequest servletRequest) {
        User user = CurrentUser.get(session);
        PaymentUrls urls = urlResolver.resolve(servletRequest);
        paymentService.mockConfirm(user.getId(), paymentNo, urls);
        return ApiResponse.success();
    }

    private boolean isAdmin(User user) {
        return user.getRole() != null && user.getRole() == 1;
    }
}
