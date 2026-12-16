package com.example.ecommerce.service.impl;

import com.example.ecommerce.common.BusinessException;
import com.example.ecommerce.entity.User;
import com.example.ecommerce.mapper.UserMapper;
import com.example.ecommerce.service.UserService;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

@Service
public class UserServiceImpl implements UserService {
    private final UserMapper userMapper;
    private final PasswordEncoder passwordEncoder;

    public UserServiceImpl(UserMapper userMapper, PasswordEncoder passwordEncoder) {
        this.userMapper = userMapper;
        this.passwordEncoder = passwordEncoder;
    }

    @Override
    public User login(String username, String password) {
        User user = userMapper.findByUsername(username);
        if (user == null || !passwordEncoder.matches(password, user.getPassword())) {
            return null;
        }
        return user;
    }

    @Override
    public void register(User user) {
        if (userMapper.findByUsername(user.getUsername()) != null) {
            throw BusinessException.conflict("USERNAME_EXISTS", "用户名已存在");
        }
        user.setRole(0);
        user.setPassword(passwordEncoder.encode(user.getPassword()));
        userMapper.insert(user);
    }

    @Override
    public User findById(Long id) {
        return userMapper.findById(id);
    }

    @Override
    public void update(User user) {
        userMapper.update(user);
    }

    @Override
    public User updateProfile(Long userId, String email, String phone, String address) {
        User stored = requireUser(userId);
        stored.setEmail(email == null ? null : email.trim());
        stored.setPhone(phone == null ? null : phone.trim());
        stored.setAddress(address == null ? null : address.trim());
        userMapper.update(stored);
        return userMapper.findById(userId);
    }

    @Override
    public void changePassword(Long userId, String currentPassword, String newPassword) {
        User stored = requireUser(userId);
        if (!passwordEncoder.matches(currentPassword, stored.getPassword())) {
            throw BusinessException.badRequest("当前密码不正确");
        }
        if (passwordEncoder.matches(newPassword, stored.getPassword())) {
            throw BusinessException.badRequest("新密码不能与当前密码相同");
        }
        stored.setPassword(passwordEncoder.encode(newPassword));
        userMapper.update(stored);
    }

    private User requireUser(Long userId) {
        User stored = userMapper.findById(userId);
        if (stored == null) {
            throw BusinessException.notFound("用户不存在");
        }
        return stored;
    }
}
