package com.example.ecommerce.security;

import com.example.ecommerce.common.ApiResponse;
import tools.jackson.databind.ObjectMapper;
import org.springframework.http.MediaType;
import org.springframework.web.filter.OncePerRequestFilter;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import java.io.IOException;
import java.nio.charset.StandardCharsets;

/**
 * 轻量 CSRF 校验：除支付异步通知外，所有不安全的 /api 请求都必须携带 Session 中签发的 Token。
 * Token 可放在 X-CSRF-TOKEN 请求头或 _csrf 表单参数中。
 */
public class CsrfFilter extends OncePerRequestFilter {
    private static final String NOTIFY_PATH_PREFIX = "/api/payment/notify";

    private final CsrfTokenRepository tokenRepository;
    private final SecurityProperties properties;
    private final ObjectMapper objectMapper;

    public CsrfFilter(CsrfTokenRepository tokenRepository, SecurityProperties properties,
                      ObjectMapper objectMapper) {
        this.tokenRepository = tokenRepository;
        this.properties = properties;
        this.objectMapper = objectMapper;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        if (!properties.isCsrfEnabled()) {
            return true;
        }
        String method = request.getMethod();
        boolean unsafe = "POST".equalsIgnoreCase(method) || "PUT".equalsIgnoreCase(method)
                || "DELETE".equalsIgnoreCase(method) || "PATCH".equalsIgnoreCase(method);
        if (!unsafe) {
            return true;
        }
        String path = request.getRequestURI();
        if (path == null) {
            return false;
        }
        int apiIndex = path.indexOf(NOTIFY_PATH_PREFIX);
        if (apiIndex < 0) {
            return false;
        }
        String remainder = path.substring(apiIndex + NOTIFY_PATH_PREFIX.length());
        // 仅排除 /notify、/notify/wechat、/notify/douyin，不排除其他支付接口。
        return remainder.isEmpty() || "/".equals(remainder) || "/mock".equals(remainder)
                || "/wechat".equals(remainder) || "/douyin".equals(remainder);
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                                    FilterChain filterChain) throws ServletException, IOException {
        HttpSession session = request.getSession(false);
        String token = request.getHeader(CsrfTokenRepository.HEADER_NAME);
        if (token == null || token.trim().isEmpty()) {
            token = request.getParameter(CsrfTokenRepository.PARAMETER_NAME);
        }
        if (tokenRepository.matches(session, token)) {
            filterChain.doFilter(request, response);
            return;
        }

        response.setStatus(HttpServletResponse.SC_FORBIDDEN);
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        objectMapper.writeValue(response.getWriter(),
                ApiResponse.error("CSRF_INVALID", "安全校验失败，请刷新页面后重试"));
    }
}
