package com.example.ecommerce.controller;

import com.example.ecommerce.common.ApiResponse;
import com.example.ecommerce.common.BusinessException;
import com.example.ecommerce.common.CurrentUser;
import com.example.ecommerce.dto.LoginRequest;
import com.example.ecommerce.dto.PasswordChangeRequest;
import com.example.ecommerce.dto.ProfileUpdateRequest;
import com.example.ecommerce.dto.RegisterRequest;
import com.example.ecommerce.dto.UserView;
import com.example.ecommerce.entity.User;
import com.example.ecommerce.security.CsrfTokenRepository;
import com.example.ecommerce.security.LoginAttemptService;
import com.example.ecommerce.service.UserService;
import org.springframework.web.bind.annotation.*;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;

@RestController
@RequestMapping("/api/user")
public class UserController {
    private final UserService userService;
    private final CsrfTokenRepository csrfTokenRepository;
    private final LoginAttemptService loginAttemptService;

    public UserController(UserService userService, CsrfTokenRepository csrfTokenRepository,
                          LoginAttemptService loginAttemptService) {
        this.userService = userService;
        this.csrfTokenRepository = csrfTokenRepository;
        this.loginAttemptService = loginAttemptService;
    }

    @GetMapping("/csrf-token")
    public ApiResponse<CsrfTokenView> csrfToken(HttpServletRequest request) {
        HttpSession session = request.getSession(true);
        return ApiResponse.success(new CsrfTokenView(csrfTokenRepository.getOrCreate(session),
                CsrfTokenRepository.HEADER_NAME));
    }

    @PostMapping("/login")
    public ApiResponse<UserView> login(@Valid @RequestBody LoginRequest request,
                                       HttpServletRequest httpRequest) {
        String clientIp = resolveClientIp(httpRequest);
        String username = request.getUsername().trim();
        if (!loginAttemptService.tryAcquire(username, clientIp)) {
            throw new BusinessException(org.springframework.http.HttpStatus.TOO_MANY_REQUESTS,
                    "LOGIN_TOO_MANY_ATTEMPTS", "登录失败次数过多，请稍后再试");
        }
        User user = userService.login(username, request.getPassword());
        if (user == null) {
            throw BusinessException.unauthorized("用户名或密码错误");
        }
        loginAttemptService.recordSuccess(username, clientIp);
        HttpSession oldSession = httpRequest.getSession(false);
        if (oldSession != null) {
            oldSession.invalidate();
        }
        HttpSession session = httpRequest.getSession(true);
        user.setPassword(null);
        session.setAttribute(CurrentUser.SESSION_KEY, user);
        csrfTokenRepository.rotate(session);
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
        return ApiResponse.success(UserView.from(requireLogin(session)));
    }

    @PutMapping("/profile")
    public ApiResponse<UserView> updateProfile(@Valid @RequestBody ProfileUpdateRequest request,
                                               HttpSession session) {
        User current = requireLogin(session);
        User updated = userService.updateProfile(current.getId(), request.getEmail(),
                request.getPhone(), request.getAddress());
        updated.setPassword(null);
        session.setAttribute(CurrentUser.SESSION_KEY, updated);
        return ApiResponse.success(UserView.from(updated));
    }

    @PutMapping("/password")
    public ApiResponse<Void> changePassword(@Valid @RequestBody PasswordChangeRequest request,
                                             HttpServletRequest httpRequest) {
        User current = requireLogin(httpRequest.getSession(false));
        userService.changePassword(current.getId(), request.getCurrentPassword(), request.getNewPassword());
        HttpSession session = httpRequest.getSession(false);
        if (session != null) {
            session.invalidate();
        }
        return ApiResponse.success();
    }

    @PostMapping("/logout")
    public ApiResponse<Void> logout(HttpServletRequest request) {
        HttpSession session = request.getSession(false);
        if (session != null) {
            session.invalidate();
        }
        return ApiResponse.success();
    }

    private User requireLogin(HttpSession session) {
        User user = CurrentUser.get(session);
        if (user == null) {
            throw BusinessException.unauthorized("请先登录");
        }
        return user;
    }

    private String resolveClientIp(HttpServletRequest request) {
        // 仅信任 remoteAddr；若部署在可信反向代理后，应由代理覆盖该值并限制直接访问应用端口。
        return request.getRemoteAddr();
    }

    public static final class CsrfTokenView {
        private final String token;
        private final String headerName;

        public CsrfTokenView(String token, String headerName) {
            this.token = token;
            this.headerName = headerName;
        }

        public String getToken() { return token; }
        public String getHeaderName() { return headerName; }
    }
}
