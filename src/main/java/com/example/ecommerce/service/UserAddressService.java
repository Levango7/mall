package com.example.ecommerce.service;

import com.example.ecommerce.dto.AddressRequest;
import com.example.ecommerce.entity.UserAddress;

import java.util.List;

public interface UserAddressService {
    List<UserAddress> list(Long userId);

    UserAddress create(Long userId, AddressRequest request);

    UserAddress update(Long userId, Long addressId, AddressRequest request);

    void delete(Long userId, Long addressId);

    void setDefault(Long userId, Long addressId);
}
