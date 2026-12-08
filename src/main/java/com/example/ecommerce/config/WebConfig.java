package com.example.ecommerce.config;

import com.example.ecommerce.common.ApiResponse;
import com.example.ecommerce.common.CurrentUser;
import com.example.ecommerce.entity.User;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.ResourceHandlerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import javax.servlet.http.HttpSession;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.concurrent.TimeUnit;

@Configuration
public class WebConfig implements WebMvcConfigurer {
    private final ObjectMapper objectMapper;
    private final String attachmentDir;
    private final String attachmentUrlPrefix;

    public WebConfig(ObjectMapper objectMapper,
                     @Value("${app.after-sale.attachment-dir:uploads/refund}") String attachmentDir,
                     @Value("${app.after-sale.attachment-url-prefix:/uploads/refund}")
                             String attachmentUrlPrefix) {
        this.objectMapper = objectMapper;
        this.attachmentDir = attachmentDir;
        this.attachmentUrlPrefix = attachmentUrlPrefix;
    }

    @Override
    public void addResourceHandlers(ResourceHandlerRegistry registry) {
        Path dir = Paths.get(attachmentDir).toAbsolutePath().normalize();
        String location = dir.toUri().toString();
        if (!location.endsWith("/")) {
            location = location + "/";
        }
        registry.addResourceHandler(normalizePrefix(attachmentUrlPrefix) + "/**")
                .addResourceLocations(location)
                .setCacheControl(CacheControl.maxAge(1, TimeUnit.HOURS));
    }

    private String normalizePrefix(String prefix) {
        String value = prefix == null || prefix.trim().isEmpty() ? "/uploads/refund" : prefix.trim();
        if (!value.startsWith("/")) {
            value = "/" + value;
        }
        while (value.endsWith("/")) {
            value = value.substring(0, value.length() - 1);
        }
        return value;
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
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
