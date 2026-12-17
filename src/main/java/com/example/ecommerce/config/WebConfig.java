package com.example.ecommerce.config;

import com.example.ecommerce.common.ApiResponse;
import com.example.ecommerce.common.CurrentUser;
import com.example.ecommerce.entity.User;
import tools.jackson.databind.ObjectMapper;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import java.nio.charset.StandardCharsets;

@Configuration
public class WebConfig implements WebMvcConfigurer {
    private static final String LONG_LIVED_ASSET_CACHE = "public, max-age=604800";
    private static final String SHORT_LIVED_ASSET_CACHE = "public, max-age=3600";

    private final ObjectMapper objectMapper;

    public WebConfig(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        // 静态资源缓存：图片与第三方库长缓存，公共样式脚本短缓存，HTML 页面保持不强制缓存
        registry.addInterceptor(new HandlerInterceptor() {
            @Override
            public boolean preHandle(HttpServletRequest request, HttpServletResponse response,
                                     Object handler) {
                String method = request.getMethod();
                if (!"GET".equalsIgnoreCase(method) && !"HEAD".equalsIgnoreCase(method)) {
                    return true;
                }
                String uri = request.getRequestURI();
                if (uri.endsWith("/common.css") || uri.endsWith("/common.js")) {
                    response.setHeader(HttpHeaders.CACHE_CONTROL, SHORT_LIVED_ASSET_CACHE);
                } else {
                    response.setHeader(HttpHeaders.CACHE_CONTROL, LONG_LIVED_ASSET_CACHE);
                }
                return true;
            }
        }).addPathPatterns("/vendor/**", "/brand/**", "/images/**", "/common.css", "/common.js");

        registry.addInterceptor(new HandlerInterceptor() {
            @Override
            public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler)
                    throws Exception {
                if ("OPTIONS".equalsIgnoreCase(request.getMethod())) {
                    return true;
                }
                HttpSession session = request.getSession(false);
                User user = CurrentUser.getOrNull(session);
                if (user == null) {
                    response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
                    response.setCharacterEncoding(StandardCharsets.UTF_8.name());
                    response.setContentType(MediaType.APPLICATION_JSON_VALUE);
                    objectMapper.writeValue(response.getWriter(),
                            ApiResponse.error("UNAUTHORIZED", "请先登录"));
                    return false;
                }
                return true;
            }
        })
                .addPathPatterns("/api/**")
                .excludePathPatterns(
                        "/api/user/login",
                        "/api/user/register",
                        "/api/user/csrf-token",
                        "/api/product/list",
                        "/api/product/page",
                        "/api/product/detail/**",
                        "/api/product/*/skus",
                        "/api/review/product/*",
                        "/api/category/list",
                        "/api/payment/channels",
                        "/api/payment/notify",
                        "/api/payment/notify/mock",
                        "/api/payment/notify/wechat",
                        "/api/payment/notify/douyin",
                        "/api/payment/return"
                );
    }
}
