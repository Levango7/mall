package com.example.ecommerce.mapper;

import com.example.ecommerce.entity.User;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface UserMapper {
    User findById(Long id);
    User findByUsername(String username);
    /** 注册用户总数，用于管理端经营概览 */
    long countAll();
    void insert(User user);
    void update(User user);
    void delete(Long id);
}
