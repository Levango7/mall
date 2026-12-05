package com.example.ecommerce.controller;

import com.example.ecommerce.common.ApiResponse;
import com.example.ecommerce.common.BusinessException;
import com.example.ecommerce.common.CurrentUser;
import com.example.ecommerce.dto.RefundApplyRequest;
import com.example.ecommerce.dto.RefundAuditRequest;
import com.example.ecommerce.dto.RefundView;
import com.example.ecommerce.entity.User;
import com.example.ecommerce.service.RefundService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import javax.servlet.http.HttpSession;
import javax.validation.Valid;
import java.util.List;

@RestController
@RequestMapping("/api/refund")
public class RefundController {
    private final RefundService refundService;

    public RefundController(RefundService refundService) {
        this.refundService = refundService;
    }

    @PostMapping("/apply")
    public ApiResponse<RefundView> apply(@Valid @RequestBody RefundApplyRequest request, HttpSession session) {
        User user = CurrentUser.get(session);
        return ApiResponse.success(refundService.apply(user.getId(), request));
    }

    @PostMapping("/{refundNo}/approve")
    public ApiResponse<RefundView> approve(@PathVariable String refundNo,
                                           @Valid @RequestBody(required = false) RefundAuditRequest request,
                                           HttpSession session) {
        requireAdmin(CurrentUser.get(session));
        return ApiResponse.success(refundService.approve(refundNo, remarkOf(request)));
    }

    @PostMapping("/{refundNo}/reject")
    public ApiResponse<RefundView> reject(@PathVariable String refundNo,
                                          @Valid @RequestBody(required = false) RefundAuditRequest request,
                                          HttpSession session) {
        requireAdmin(CurrentUser.get(session));
        return ApiResponse.success(refundService.reject(refundNo, remarkOf(request)));
    }

    @PostMapping("/{refundNo}/sync")
    public ApiResponse<RefundView> sync(@PathVariable String refundNo, HttpSession session) {
        requireAdmin(CurrentUser.get(session));
        return ApiResponse.success(refundService.sync(refundNo));
    }

    @PostMapping("/{refundNo}/cancel")
    public ApiResponse<RefundView> cancel(@PathVariable String refundNo, HttpSession session) {
        User user = CurrentUser.get(session);
        return ApiResponse.success(refundService.cancel(user.getId(), refundNo));
    }

    @GetMapping("/list")
    public ApiResponse<List<RefundView>> list(HttpSession session) {
        User user = CurrentUser.get(session);
        return ApiResponse.success(refundService.list(user.getId(), isAdmin(user)));
    }

    @GetMapping("/detail")
    public ApiResponse<RefundView> detail(@RequestParam String refundNo, HttpSession session) {
        User user = CurrentUser.get(session);
        return ApiResponse.success(refundService.detail(user.getId(), isAdmin(user), refundNo));
    }

    private String remarkOf(RefundAuditRequest request) {
        return request == null ? null : request.getRemark();
    }

    private void requireAdmin(User user) {
        if (!isAdmin(user)) {
            throw BusinessException.forbidden("只有管理员可以审批退款");
        }
    }

    private boolean isAdmin(User user) {
        return user.getRole() != null && user.getRole() == 1;
    }
}
