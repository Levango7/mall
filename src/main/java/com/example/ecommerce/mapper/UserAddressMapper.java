package com.example.ecommerce.mapper;

import com.example.ecommerce.entity.UserAddress;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

@Mapper
public interface UserAddressMapper {
    /** 用户未删除的地址，默认地址优先，其余按创建时间倒序 */
    List<UserAddress> findActiveByUserId(Long userId);

    UserAddress findByIdAndUserId(@Param("id") Long id, @Param("userId") Long userId);

    UserAddress findDefaultByUserId(Long userId);

    int countActiveByUserId(Long userId);

    int clearDefault(Long userId);

    void insert(UserAddress address);

    int update(UserAddress address);

    int softDelete(@Param("id") Long id, @Param("userId") Long userId);

    int setDefault(@Param("id") Long id, @Param("userId") Long userId);
}
