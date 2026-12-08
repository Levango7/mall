package com.example.ecommerce.service.impl;

import com.example.ecommerce.common.BusinessException;
import com.example.ecommerce.dto.AddressRequest;
import com.example.ecommerce.entity.UserAddress;
import com.example.ecommerce.mapper.UserAddressMapper;
import com.example.ecommerce.service.UserAddressService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
public class UserAddressServiceImpl implements UserAddressService {
    /** 单个用户最多保留的地址数量，避免演示数据无限增长 */
    private static final int MAX_ADDRESSES = 20;

    private final UserAddressMapper userAddressMapper;

    public UserAddressServiceImpl(UserAddressMapper userAddressMapper) {
        this.userAddressMapper = userAddressMapper;
    }

    @Override
    public List<UserAddress> list(Long userId) {
        return userAddressMapper.findActiveByUserId(userId);
    }

    @Override
    @Transactional
    public UserAddress create(Long userId, AddressRequest request) {
        int count = userAddressMapper.countActiveByUserId(userId);
        if (count >= MAX_ADDRESSES) {
            throw BusinessException.badRequest("地址数量已达上限，请先删除不常用的地址");
        }
        boolean makeDefault = Boolean.TRUE.equals(request.getIsDefault()) || count == 0;
        UserAddress address = new UserAddress();
        address.setUserId(userId);
        address.setRecipientName(request.getRecipientName().trim());
        address.setPhone(request.getPhone().trim());
        address.setAddress(request.getAddress().trim());
        address.setIsDefault(makeDefault);
        if (makeDefault) {
            userAddressMapper.clearDefault(userId);
        }
        userAddressMapper.insert(address);
        return userAddressMapper.findByIdAndUserId(address.getId(), userId);
    }

    @Override
    @Transactional
    public UserAddress update(Long userId, Long addressId, AddressRequest request) {
        UserAddress existing = requireAddress(userId, addressId);
        boolean newDefault = request.getIsDefault() == null
                ? Boolean.TRUE.equals(existing.getIsDefault())
                : request.getIsDefault();
        if (newDefault && !Boolean.TRUE.equals(existing.getIsDefault())) {
            userAddressMapper.clearDefault(userId);
        }
        existing.setRecipientName(request.getRecipientName().trim());
        existing.setPhone(request.getPhone().trim());
        existing.setAddress(request.getAddress().trim());
        existing.setIsDefault(newDefault);
        int updated = userAddressMapper.update(existing);
        if (updated == 0) {
            throw BusinessException.notFound("地址不存在");
        }
        return userAddressMapper.findByIdAndUserId(addressId, userId);
    }

    @Override
    @Transactional
    public void delete(Long userId, Long addressId) {
        UserAddress existing = requireAddress(userId, addressId);
        int deleted = userAddressMapper.softDelete(addressId, userId);
        if (deleted == 0) {
            throw BusinessException.notFound("地址不存在");
        }
        if (Boolean.TRUE.equals(existing.getIsDefault())) {
            List<UserAddress> remaining = userAddressMapper.findActiveByUserId(userId);
            if (!remaining.isEmpty()) {
                userAddressMapper.setDefault(remaining.get(0).getId(), userId);
            }
        }
    }

    @Override
    @Transactional
    public void setDefault(Long userId, Long addressId) {
        requireAddress(userId, addressId);
        userAddressMapper.clearDefault(userId);
        if (userAddressMapper.setDefault(addressId, userId) == 0) {
            throw BusinessException.notFound("地址不存在");
        }
    }

    private UserAddress requireAddress(Long userId, Long addressId) {
        if (addressId == null) {
            throw BusinessException.badRequest("地址 ID 不能为空");
        }
        UserAddress address = userAddressMapper.findByIdAndUserId(addressId, userId);
        if (address == null) {
            throw BusinessException.notFound("地址不存在");
        }
        return address;
    }
}
