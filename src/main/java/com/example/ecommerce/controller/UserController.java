package com.example.ecommerce.controller;

import com.example.ecommerce.common.ApiResponse;
import com.example.ecommerce.common.BusinessException;
import com.example.ecommerce.common.CurrentUser;
import com.example.ecommerce.dto.LoginRequest;
import com.example.ecommerce.dto.RegisterRequest;
import com.example.ecommerce.dto.UserView;
import com.example.ecommerce.entity.User;
import com.example.ecommerce.service.UserService;
import org.springframework.web.bind.annotation.*;

import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpSession;
import javax.validation.Valid;

@RestController
@RequestMapping("/api/user")
public class UserController {
    private final UserService userService;

    public UserController(UserService userService) {
        this.userService = userService;
    }

    @PostMapping("/login")
    public ApiResponse<UserView> login(@Valid @RequestBody LoginRequest request,
                                       HttpServletRequest httpRequest) {
        User user = userService.login(request.getUsername(), request.getPassword());
        if (user == null) {
            throw BusinessException.unauthorized("用户名或密码错误");
        }
        HttpSession oldSession = httpRequest.getSession(false);
        if (oldSession != null) {
            oldSession.invalidate();
        }
        HttpSession session = httpRequest.getSession(true);
        user.setPassword(null);
        session.setAttribute(CurrentUser.SESSION_KEY, user);
        return ApiResponse.success(UserView.from(user));
    }

    @PostMapping("/register")
    public ApiResponse<UserView> register(@Valid @RequestBody RegisterRequest request) {
        User user = new User();
        user.setUsername(request.getUsername().trim());
        user.setPassword(request.getPassword());
        user.setEmail(request.getEmail().trim());
        user.setPhone(request.getPhone().trim());
        user.setAddress(request.getAddress().trim());
        userService.register(user);
        return ApiResponse.success(UserView.from(user));
    }

    @GetMapping("/info")
    public ApiResponse<UserView> getUserInfo(HttpSession session) {
        return ApiResponse.success(UserView.from(CurrentUser.get(session)));
    }

    @PostMapping("/logout")
    public ApiResponse<Void> logout(HttpServletRequest request) {
        HttpSession session = request.getSession(false);
        if (session != null) {
            session.invalidate();
        }
        return ApiResponse.success();
    }
}
