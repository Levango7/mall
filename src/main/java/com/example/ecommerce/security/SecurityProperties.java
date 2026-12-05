package com.example.ecommerce.security;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "app.security")
public class SecurityProperties {
    /** 状态变更接口是否校验 CSRF Token；测试可关闭，生产必须开启 */
    private boolean csrfEnabled = true;
    /** 登录失败达到该次数后临时锁定 */
    private int loginMaxFailures = 5;
    /** 登录失败计数窗口/锁定时长（分钟） */
    private int loginWindowMinutes = 10;

    public boolean isCsrfEnabled() { return csrfEnabled; }
    public void setCsrfEnabled(boolean csrfEnabled) { this.csrfEnabled = csrfEnabled; }

    public int getLoginMaxFailures() { return loginMaxFailures; }
    public void setLoginMaxFailures(int loginMaxFailures) { this.loginMaxFailures = loginMaxFailures; }

    public int getLoginWindowMinutes() { return loginWindowMinutes; }
    public void setLoginWindowMinutes(int loginWindowMinutes) { this.loginWindowMinutes = loginWindowMinutes; }
}
