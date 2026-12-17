package com.example.ecommerce.controller;

import com.example.ecommerce.common.ApiResponse;
import com.example.ecommerce.common.BusinessException;
import com.example.ecommerce.common.CurrentUser;
import com.example.ecommerce.dto.AfterSaleTicketAuditRequest;
import com.example.ecommerce.dto.AfterSaleTicketRequest;
import com.example.ecommerce.dto.AfterSaleTicketView;
import com.example.ecommerce.dto.PageView;
import com.example.ecommerce.dto.PlatformInterventionRequest;
import com.example.ecommerce.entity.User;
import com.example.ecommerce.service.AfterSaleTicketService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;
import java.util.List;

@RestController
@RequestMapping("/api/after-sale/tickets")
public class AfterSaleTicketController {
    private final AfterSaleTicketService afterSaleTicketService;

    public AfterSaleTicketController(AfterSaleTicketService afterSaleTicketService) {
        this.afterSaleTicketService = afterSaleTicketService;
    }

    /** 买家提交换货或维修申请 */
    @PostMapping
    public ApiResponse<AfterSaleTicketView> create(@Valid @RequestBody AfterSaleTicketRequest request,
                                                   HttpSession session) {
        User user = CurrentUser.get(session);
        return ApiResponse.success(afterSaleTicketService.create(user.getId(), request));
    }

    /** 买家查看自己的工单；传 orderId 时只返回该订单的工单 */
    @GetMapping
    public ApiResponse<List<AfterSaleTicketView>> list(@RequestParam(required = false) Long orderId,
                                                       HttpSession session) {
        User user = CurrentUser.get(session);
        return ApiResponse.success(afterSaleTicketService.listForBuyer(user.getId(), orderId));
    }

    /** 管理员分页查看全部工单 */
    @GetMapping("/admin")
    public ApiResponse<PageView<AfterSaleTicketView>> adminList(
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "10") int size,
            @RequestParam(required = false) Integer status,
            @RequestParam(required = false) Integer type,
            @RequestParam(required = false) String keyword,
            HttpSession session) {
        requireAdmin(CurrentUser.get(session));
        return ApiResponse.success(afterSaleTicketService.adminList(page, size, status, type, keyword));
    }

    @GetMapping("/{ticketNo}")
    public ApiResponse<AfterSaleTicketView> detail(@PathVariable String ticketNo, HttpSession session) {
        User user = CurrentUser.get(session);
        return ApiResponse.success(afterSaleTicketService.detail(
                user.getId(), isAdmin(user), ticketNo));
    }

    @PostMapping("/{ticketNo}/cancel")
    public ApiResponse<AfterSaleTicketView> cancel(@PathVariable String ticketNo, HttpSession session) {
        User user = CurrentUser.get(session);
        return ApiResponse.success(afterSaleTicketService.cancel(user.getId(), ticketNo));
    }

    @PostMapping("/{ticketNo}/intervene")
    public ApiResponse<AfterSaleTicketView> intervene(@PathVariable String ticketNo,
                                                      @Valid @RequestBody PlatformInterventionRequest request,
                                                      HttpSession session) {
        User user = CurrentUser.get(session);
        return ApiResponse.success(afterSaleTicketService.requestPlatformIntervention(
                user.getId(), ticketNo, request.getReason()));
    }

    @PostMapping("/{ticketNo}/approve")
    public ApiResponse<AfterSaleTicketView> approve(@PathVariable String ticketNo,
                                                    @Valid @RequestBody(required = false) AfterSaleTicketAuditRequest request,
                                                    HttpSession session) {
        requireAdmin(CurrentUser.get(session));
        return ApiResponse.success(afterSaleTicketService.approve(ticketNo, remarkOf(request)));
    }

    @PostMapping("/{ticketNo}/reject")
    public ApiResponse<AfterSaleTicketView> reject(@PathVariable String ticketNo,
                                                   @Valid @RequestBody(required = false) AfterSaleTicketAuditRequest request,
                                                   HttpSession session) {
        requireAdmin(CurrentUser.get(session));
        return ApiResponse.success(afterSaleTicketService.reject(ticketNo, remarkOf(request)));
    }

    @PostMapping("/{ticketNo}/complete")
    public ApiResponse<AfterSaleTicketView> complete(@PathVariable String ticketNo,
                                                     @Valid @RequestBody(required = false) AfterSaleTicketAuditRequest request,
                                                     HttpSession session) {
        requireAdmin(CurrentUser.get(session));
        return ApiResponse.success(afterSaleTicketService.complete(ticketNo, remarkOf(request)));
    }

    private String remarkOf(AfterSaleTicketAuditRequest request) {
        return request == null ? null : request.getRemark();
    }

    private void requireAdmin(User user) {
        if (!isAdmin(user)) {
            throw BusinessException.forbidden("只有管理员可以处理售后工单");
        }
    }

    private boolean isAdmin(User user) {
        return user.getRole() != null && user.getRole() == 1;
    }
}
