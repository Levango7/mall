package com.example.ecommerce.controller;

import com.example.ecommerce.common.ApiResponse;
import com.example.ecommerce.common.CurrentUser;
import com.example.ecommerce.dto.AddressRequest;
import com.example.ecommerce.entity.User;
import com.example.ecommerce.entity.UserAddress;
import com.example.ecommerce.service.UserAddressService;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;
import java.util.List;

@RestController
@RequestMapping("/api/user/address")
public class UserAddressController {
    private final UserAddressService userAddressService;

    public UserAddressController(UserAddressService userAddressService) {
        this.userAddressService = userAddressService;
    }

    @GetMapping("/list")
    public ApiResponse<List<UserAddress>> list(HttpSession session) {
        User user = CurrentUser.get(session);
        return ApiResponse.success(userAddressService.list(user.getId()));
    }

    @PostMapping("/add")
    public ApiResponse<UserAddress> add(@Valid @RequestBody AddressRequest request, HttpSession session) {
        User user = CurrentUser.get(session);
        return ApiResponse.success(userAddressService.create(user.getId(), request));
    }

    @PutMapping("/update/{id}")
    public ApiResponse<UserAddress> update(@PathVariable Long id,
                                           @Valid @RequestBody AddressRequest request,
                                           HttpSession session) {
        User user = CurrentUser.get(session);
        return ApiResponse.success(userAddressService.update(user.getId(), id, request));
    }

    @DeleteMapping("/delete/{id}")
    public ApiResponse<Void> delete(@PathVariable Long id, HttpSession session) {
        User user = CurrentUser.get(session);
        userAddressService.delete(user.getId(), id);
        return ApiResponse.success();
    }

    @PostMapping("/default/{id}")
    public ApiResponse<Void> setDefault(@PathVariable Long id, HttpSession session) {
        User user = CurrentUser.get(session);
        userAddressService.setDefault(user.getId(), id);
        return ApiResponse.success();
    }
}
