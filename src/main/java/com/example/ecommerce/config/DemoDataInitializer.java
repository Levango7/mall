package com.example.ecommerce.config;

import com.example.ecommerce.entity.User;
import com.example.ecommerce.mapper.UserMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

@Component
public class DemoDataInitializer implements ApplicationRunner {
    private static final Logger log = LoggerFactory.getLogger(DemoDataInitializer.class);

    private final UserMapper userMapper;
    private final PasswordEncoder passwordEncoder;
    private final boolean enabled;
    private final String adminPassword;

    public DemoDataInitializer(UserMapper userMapper, PasswordEncoder passwordEncoder,
                                @Value("${app.demo.admin-enabled:true}") boolean enabled,
                                @Value("${app.demo.admin-password:}") String adminPassword) {
        this.userMapper = userMapper;
        this.passwordEncoder = passwordEncoder;
        this.enabled = enabled;
        this.adminPassword = adminPassword;
    }

    @Override
    public void run(ApplicationArguments args) {
        if (!enabled || userMapper.findByUsername("admin") != null) {
            return;
        }
        if (adminPassword == null || adminPassword.trim().isEmpty()) {
            log.warn("未设置 APP_DEMO_ADMIN_PASSWORD，跳过创建本地演示管理员");
            return;
        }
        User admin = new User();
        admin.setUsername("admin");
        admin.setPassword(passwordEncoder.encode(adminPassword));
        admin.setEmail("admin@example.local");
        admin.setPhone("13800000000");
        admin.setAddress("本地演示管理员");
        admin.setRole(1);
        userMapper.insert(admin);
    }
}
