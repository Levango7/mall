package com.example.ecommerce.controller;

import com.example.ecommerce.common.ApiResponse;
import com.example.ecommerce.common.BusinessException;
import com.example.ecommerce.common.CurrentUser;
import com.example.ecommerce.dto.RefundApplyRequest;
import com.example.ecommerce.dto.RefundAttachmentView;
import com.example.ecommerce.dto.RefundAuditLogView;
import com.example.ecommerce.dto.RefundAuditRequest;
import com.example.ecommerce.dto.RefundQuoteView;
import com.example.ecommerce.dto.RefundReturnShipRequest;
import com.example.ecommerce.dto.RefundableOrderView;
import com.example.ecommerce.dto.RefundView;
import com.example.ecommerce.dto.PlatformInterventionRequest;
import com.example.ecommerce.entity.User;
import com.example.ecommerce.service.RefundAttachmentService;
import com.example.ecommerce.service.RefundService;
import org.springframework.core.io.Resource;
import org.springframework.http.CacheControl;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;
import java.nio.charset.StandardCharsets;
import java.util.List;

@RestController
@RequestMapping("/api/refund")
public class RefundController {
    private final RefundService refundService;
    private final RefundAttachmentService refundAttachmentService;

    public RefundController(RefundService refundService,
                            RefundAttachmentService refundAttachmentService) {
        this.refundService = refundService;
        this.refundAttachmentService = refundAttachmentService;
    }

    @PostMapping("/apply")
    public ApiResponse<RefundView> apply(@Valid @RequestBody RefundApplyRequest request, HttpSession session) {
        User user = CurrentUser.get(session);
        return ApiResponse.success(refundService.apply(user.getId(), request));
    }

    @GetMapping("/order/{orderId}/refundable")
    public ApiResponse<RefundableOrderView> refundable(@PathVariable Long orderId, HttpSession session) {
        User user = CurrentUser.get(session);
        return ApiResponse.success(refundService.refundable(user.getId(), orderId));
    }

    @PostMapping("/quote")
    public ApiResponse<RefundQuoteView> quote(@Valid @RequestBody RefundApplyRequest request,
                                              HttpSession session) {
        User user = CurrentUser.get(session);
        return ApiResponse.success(refundService.quote(user.getId(), request));
    }

    @PostMapping("/{refundNo}/return-ship")
    public ApiResponse<RefundView> returnShip(@PathVariable String refundNo,
                                              @Valid @RequestBody RefundReturnShipRequest request,
                                              HttpSession session) {
        User user = CurrentUser.get(session);
        return ApiResponse.success(refundService.returnShip(user.getId(), refundNo, request));
    }

    @PostMapping("/{refundNo}/confirm-receipt")
    public ApiResponse<RefundView> confirmReceipt(@PathVariable String refundNo,
                                                  @Valid @RequestBody(required = false) RefundAuditRequest request,
                                                  HttpSession session) {
        User user = CurrentUser.get(session);
        requireAdmin(user);
        return ApiResponse.success(refundService.confirmReturnReceipt(refundNo, user.getId(), remarkOf(request)));
    }

    @PostMapping("/{refundNo}/approve")
    public ApiResponse<RefundView> approve(@PathVariable String refundNo,
                                           @Valid @RequestBody(required = false) RefundAuditRequest request,
                                           HttpSession session) {
        User user = CurrentUser.get(session);
        requireAdmin(user);
        return ApiResponse.success(refundService.approve(refundNo, user.getId(), remarkOf(request)));
    }

    @PostMapping("/{refundNo}/reject")
    public ApiResponse<RefundView> reject(@PathVariable String refundNo,
                                          @Valid @RequestBody(required = false) RefundAuditRequest request,
                                          HttpSession session) {
        User user = CurrentUser.get(session);
        requireAdmin(user);
        return ApiResponse.success(refundService.reject(refundNo, user.getId(), remarkOf(request)));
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

    @PostMapping("/{refundNo}/platform-intervention")
    public ApiResponse<RefundView> platformIntervention(@PathVariable String refundNo,
                                                        @Valid @RequestBody PlatformInterventionRequest request,
                                                        HttpSession session) {
        User user = CurrentUser.get(session);
        return ApiResponse.success(refundService.requestPlatformIntervention(
                user.getId(), refundNo, request.getReason()));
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

    @GetMapping("/{refundNo}/audit-logs")
    public ApiResponse<List<RefundAuditLogView>> auditLogs(@PathVariable String refundNo,
                                                           HttpSession session) {
        User user = CurrentUser.get(session);
        return ApiResponse.success(refundService.auditLogs(user.getId(), isAdmin(user), refundNo));
    }

    @PostMapping(value = "/{refundNo}/attachments", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ApiResponse<RefundAttachmentView> uploadAttachment(@PathVariable String refundNo,
                                                              @RequestParam("file") MultipartFile file,
                                                              HttpSession session) {
        User user = CurrentUser.get(session);
        return ApiResponse.success(refundAttachmentService.upload(
                user.getId(), isAdmin(user), refundNo, file));
    }

    @GetMapping("/{refundNo}/attachments")
    public ApiResponse<List<RefundAttachmentView>> attachments(@PathVariable String refundNo,
                                                               HttpSession session) {
        User user = CurrentUser.get(session);
        return ApiResponse.success(refundAttachmentService.list(
                user.getId(), isAdmin(user), refundNo));
    }

    @GetMapping("/{refundNo}/attachments/{attachmentId}/file")
    public ResponseEntity<Resource> attachmentFile(@PathVariable String refundNo,
                                                   @PathVariable Long attachmentId,
                                                   HttpSession session) {
        User user = CurrentUser.get(session);
        RefundAttachmentService.AttachmentContent content = refundAttachmentService.download(
                user.getId(), isAdmin(user), refundNo, attachmentId);
        ContentDisposition disposition = ContentDisposition.inline()
                .filename(content.fileName(), StandardCharsets.UTF_8)
                .build();
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(content.contentType()))
                .contentLength(content.contentLength())
                .header(HttpHeaders.CONTENT_DISPOSITION, disposition.toString())
                .cacheControl(CacheControl.noStore())
                .body(content.resource());
    }

    @DeleteMapping("/{refundNo}/attachments/{attachmentId}")
    public ApiResponse<Void> deleteAttachment(@PathVariable String refundNo,
                                              @PathVariable Long attachmentId,
                                              HttpSession session) {
        User user = CurrentUser.get(session);
        refundAttachmentService.delete(user.getId(), isAdmin(user), refundNo, attachmentId);
        return ApiResponse.success();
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
