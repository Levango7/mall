package com.example.ecommerce.security;

import org.springframework.stereotype.Component;

import jakarta.servlet.http.HttpSession;
import java.security.SecureRandom;
import java.util.Base64;

/**
 * Session 级 CSRF Token。登录成功后调用 rotate 使旧 Token 失效，防止会话固定。
 */
@Component
public class CsrfTokenRepository {
    public static final String SESSION_KEY = "csrfToken";
    public static final String HEADER_NAME = "X-CSRF-TOKEN";
    public static final String PARAMETER_NAME = "_csrf";

    private final SecureRandom secureRandom = new SecureRandom();

    public String getOrCreate(HttpSession session) {
        String token = (String) session.getAttribute(SESSION_KEY);
        if (token == null || token.isEmpty()) {
            token = newToken();
            session.setAttribute(SESSION_KEY, token);
        }
        return token;
    }

    public void rotate(HttpSession session) {
        session.setAttribute(SESSION_KEY, newToken());
    }

    public boolean matches(HttpSession session, String supplied) {
        String expected = session == null ? null : (String) session.getAttribute(SESSION_KEY);
        return expected != null && supplied != null && constantTimeEquals(expected, supplied);
    }

    private String newToken() {
        byte[] bytes = new byte[32];
        secureRandom.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private boolean constantTimeEquals(String expected, String supplied) {
        byte[] left = expected.getBytes(java.nio.charset.StandardCharsets.UTF_8);
        byte[] right = supplied.getBytes(java.nio.charset.StandardCharsets.UTF_8);
        if (left.length != right.length) {
            return false;
        }
        int result = 0;
        for (int i = 0; i < left.length; i++) {
            result |= left[i] ^ right[i];
        }
        return result == 0;
    }
}
