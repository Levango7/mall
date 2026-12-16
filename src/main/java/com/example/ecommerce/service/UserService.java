package com.example.ecommerce.service;

import com.example.ecommerce.entity.User;

public interface UserService {
    User login(String username, String password);
    void register(User user);
    User findById(Long id);
    void update(User user);
    User updateProfile(Long userId, String email, String phone, String address);
    void changePassword(Long userId, String currentPassword, String newPassword);
}
