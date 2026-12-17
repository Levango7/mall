package com.example.ecommerce.config;

import com.example.ecommerce.security.CsrfFilter;
import com.example.ecommerce.security.CsrfTokenRepository;
import com.example.ecommerce.security.SecurityHeadersFilter;
import com.example.ecommerce.security.SecurityProperties;
import tools.jackson.databind.ObjectMapper;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.Ordered;

@Configuration
@EnableConfigurationProperties(SecurityProperties.class)
public class SecurityConfig {

    @Bean
    public FilterRegistrationBean<SecurityHeadersFilter> securityHeadersFilter() {
        FilterRegistrationBean<SecurityHeadersFilter> registration =
                new FilterRegistrationBean<>(new SecurityHeadersFilter());
        registration.setOrder(Ordered.HIGHEST_PRECEDENCE);
        registration.addUrlPatterns("/*");
        return registration;
    }

    @Bean
    public FilterRegistrationBean<CsrfFilter> csrfFilter(CsrfTokenRepository repository,
                                                         SecurityProperties properties,
                                                         ObjectMapper objectMapper) {
        FilterRegistrationBean<CsrfFilter> registration =
                new FilterRegistrationBean<>(new CsrfFilter(repository, properties, objectMapper));
        // 必须晚于 Spring Session 的 SessionRepositoryFilter（默认顺序 HIGHEST_PRECEDENCE + 50），
        // 否则 CSRF 过滤器拿到的还是容器原始请求，读不到 Redis 会话中的 Token。
        registration.setOrder(Ordered.HIGHEST_PRECEDENCE + 60);
        registration.addUrlPatterns("/api/*");
        return registration;
    }
}
