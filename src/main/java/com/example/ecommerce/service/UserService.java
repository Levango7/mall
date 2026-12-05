package com.example.ecommerce.service;

import com.example.ecommerce.entity.User;

public interface UserService {
    User login(String username, String password);
    void register(User user);
    User findById(Long id);
    void update(User user);
}
