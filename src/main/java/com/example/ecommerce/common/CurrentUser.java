package com.example.ecommerce.common;

import com.example.ecommerce.entity.User;

import jakarta.servlet.http.HttpSession;

public final class CurrentUser {
    public static final String SESSION_KEY = "user";

    private CurrentUser() {
    }

    public static User get(HttpSession session) {
        Object value = session == null ? null : session.getAttribute(SESSION_KEY);
        if (!(value instanceof User)) {
            throw BusinessException.unauthorized("请先登录");
        }
        return (User) value;
    }

    public static User getOrNull(HttpSession session) {
        Object value = session == null ? null : session.getAttribute(SESSION_KEY);
        return value instanceof User ? (User) value : null;
    }

    public static void requireAdmin(User user) {
        if (user == null || user.getRole() == null || user.getRole() != 1) {
            throw BusinessException.forbidden("需要管理员权限");
        }
    }
}
