package com.example.ecommerce.mapper;

import com.example.ecommerce.entity.User;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.Collection;
import java.util.List;

@Mapper
public interface UserMapper {
    User findById(Long id);
    List<User> findByIds(@Param("ids") Collection<Long> ids);
    User findByUsername(String username);
    /** 注册用户总数，用于管理端经营概览 */
    long countAll();
    void insert(User user);
    void update(User user);
    void delete(Long id);
}
