package com.example.ecommerce.service.impl;

import com.example.ecommerce.common.BusinessException;
import com.example.ecommerce.dto.RefundAttachmentView;
import com.example.ecommerce.dto.RefundStatus;
import com.example.ecommerce.entity.Refund;
import com.example.ecommerce.entity.RefundAttachment;
import com.example.ecommerce.mapper.RefundAttachmentMapper;
import com.example.ecommerce.mapper.RefundMapper;
import com.example.ecommerce.service.RefundAttachmentService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
public class RefundAttachmentServiceImpl implements RefundAttachmentService {
    private static final Logger log = LoggerFactory.getLogger(RefundAttachmentServiceImpl.class);
    private static final Set<String> ALLOWED_TYPES =
            new HashSet<>(Arrays.asList("jpg", "jpeg", "png", "webp", "pdf"));
    private static final Map<String, String> CONTENT_TYPES = new HashMap<>();

    static {
        CONTENT_TYPES.put("jpg", "image/jpeg");
        CONTENT_TYPES.put("jpeg", "image/jpeg");
        CONTENT_TYPES.put("png", "image/png");
        CONTENT_TYPES.put("webp", "image/webp");
        CONTENT_TYPES.put("pdf", "application/pdf");
    }
    private static final int MAX_FILE_NAME_LENGTH = 255;

    private final RefundMapper refundMapper;
    private final RefundAttachmentMapper attachmentMapper;
    private final Path baseDir;
    private final String urlPrefix;
    private final long maxBytes;
    private final int maxCount;

    public RefundAttachmentServiceImpl(RefundMapper refundMapper,
                                       RefundAttachmentMapper attachmentMapper,
                                       @Value("${app.after-sale.attachment-dir:uploads/refund}") String attachmentDir,
                                       @Value("${app.after-sale.attachment-url-prefix:/uploads/refund}")
                                               String attachmentUrlPrefix,
                                       @Value("${app.after-sale.attachment-max-bytes:5242880}")
                                               long attachmentMaxBytes,
                                       @Value("${app.after-sale.attachment-max-count:5}")
                                               int attachmentMaxCount) {
        this.refundMapper = refundMapper;
        this.attachmentMapper = attachmentMapper;
        this.baseDir = Paths.get(attachmentDir).toAbsolutePath().normalize();
        this.urlPrefix = normalizePrefix(attachmentUrlPrefix);
        this.maxBytes = Math.max(attachmentMaxBytes, 0);
        this.maxCount = Math.max(attachmentMaxCount, 0);
    }

    @Override
    public RefundAttachmentView upload(Long userId, boolean admin, String refundNo, MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw BusinessException.badRequest("请选择要上传的凭证文件");
        }
        Refund refund = requireRefund(userId, admin, refundNo);
        requirePendingAudit(refund);
        if (attachmentMapper.countByRefundId(refund.getId()) >= maxCount) {
            throw BusinessException.conflict("REFUND_ATTACHMENT_LIMIT",
                    "单个售后单最多上传 " + maxCount + " 个凭证");
        }
        if (file.getSize() > maxBytes) {
            throw BusinessException.badRequest("单个凭证不能超过 "
                    + Math.max(maxBytes / 1024 / 1024, 1) + "MB");
        }
        String originalName = cleanFileName(file.getOriginalFilename());
        String extension = StringUtils.getFilenameExtension(originalName);
        extension = extension == null ? "" : extension.toLowerCase(Locale.ROOT);
        if (!ALLOWED_TYPES.contains(extension)) {
            throw BusinessException.badRequest("凭证仅支持 jpg、jpeg、png、webp、pdf 格式");
        }

        String storedName = UUID.randomUUID().toString().replace("-", "") + "." + extension;
        Path refundDir = baseDir.resolve(String.valueOf(refund.getId()));
        Path target = refundDir.resolve(storedName).normalize();
        if (!target.startsWith(baseDir)) {
            throw BusinessException.badRequest("凭证文件名不合法");
        }
        try {
            Files.createDirectories(refundDir);
            Files.copy(file.getInputStream(), target, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException ex) {
            throw new IllegalStateException("凭证文件保存失败", ex);
        }

        RefundAttachment attachment = new RefundAttachment();
        attachment.setRefundId(refund.getId());
        attachment.setFileName(originalName);
        attachment.setFileUrl(urlPrefix + "/" + refund.getId() + "/" + storedName);
        attachment.setFileType(extension);
        attachment.setFileSize(file.getSize());
        attachment.setUploaderId(userId);
        attachment.setUploaderRole(admin ? 1 : 0);
        try {
            attachmentMapper.insert(attachment);
        } catch (RuntimeException ex) {
            deleteFileQuietly(attachment.getFileUrl());
            throw ex;
        }
        return RefundAttachmentView.from(attachment, refundNo);
    }

    @Override
    public List<RefundAttachmentView> list(Long userId, boolean admin, String refundNo) {
        Refund refund = requireRefund(userId, admin, refundNo);
        return attachmentMapper.findByRefundId(refund.getId()).stream()
                .map(attachment -> RefundAttachmentView.from(attachment, refundNo))
                .collect(Collectors.toList());
    }

    @Override
    public AttachmentContent download(Long userId, boolean admin, String refundNo, Long attachmentId) {
        if (attachmentId == null) {
            throw BusinessException.badRequest("凭证 ID 不能为空");
        }
        Refund refund = requireRefund(userId, admin, refundNo);
        RefundAttachment attachment = attachmentMapper.findByIdAndRefundId(attachmentId, refund.getId());
        if (attachment == null) {
            throw BusinessException.notFound("凭证不存在或不属于当前售后单");
        }
        Path target = resolveStoredPath(attachment.getFileUrl());
        if (target == null || !Files.isRegularFile(target)) {
            throw BusinessException.notFound("凭证文件不存在");
        }
        String contentType = CONTENT_TYPES.getOrDefault(attachment.getFileType(), "application/octet-stream");
        try {
            Resource resource = new FileSystemResource(target);
            return new AttachmentContent(attachment.getFileName(), contentType,
                    Files.size(target), resource);
        } catch (IOException ex) {
            throw new IllegalStateException("凭证文件读取失败", ex);
        }
    }

    @Override
    public void delete(Long userId, boolean admin, String refundNo, Long attachmentId) {
        if (attachmentId == null) {
            throw BusinessException.badRequest("凭证 ID 不能为空");
        }
        Refund refund = requireRefund(userId, admin, refundNo);
        if (!admin) {
            requirePendingAudit(refund);
        }
        RefundAttachment attachment = attachmentMapper.findByIdAndRefundId(attachmentId, refund.getId());
        if (attachment == null) {
            throw BusinessException.notFound("凭证不存在或不属于当前售后单");
        }
        if (attachmentMapper.deleteByIdAndRefundId(attachmentId, refund.getId()) != 1) {
            throw BusinessException.conflict("REFUND_ATTACHMENT_CHANGED", "凭证已被删除，请刷新后重试");
        }
        deleteFileQuietly(attachment.getFileUrl());
    }

    private Refund requireRefund(Long userId, boolean admin, String refundNo) {
        Refund refund = refundMapper.findByRefundNo(refundNo);
        if (refund == null || (!admin && !refund.getUserId().equals(userId))) {
            throw BusinessException.notFound("退款单不存在或无权访问");
        }
        return refund;
    }

    private void requirePendingAudit(Refund refund) {
        if (refund.getStatus() == null || refund.getStatus() != RefundStatus.PENDING_AUDIT) {
            throw BusinessException.conflict("REFUND_NOT_PENDING", "只有待审批的售后单可以维护凭证");
        }
    }

    private String cleanFileName(String originalName) {
        String cleaned = StringUtils.cleanPath(originalName == null ? "" : originalName)
                .replace('\\', '/');
        int slash = cleaned.lastIndexOf('/');
        if (slash >= 0) {
            cleaned = cleaned.substring(slash + 1);
        }
        if (cleaned.isEmpty() || ".".equals(cleaned) || "..".equals(cleaned)) {
            throw BusinessException.badRequest("凭证文件名不合法");
        }
        if (cleaned.length() > MAX_FILE_NAME_LENGTH) {
            String extension = StringUtils.getFilenameExtension(cleaned);
            int keep = MAX_FILE_NAME_LENGTH - (extension == null ? 0 : extension.length() + 1);
            cleaned = cleaned.substring(0, Math.max(keep, 1))
                    + (extension == null ? "" : "." + extension);
        }
        return cleaned;
    }

    private void deleteFileQuietly(String fileUrl) {
        Path target = resolveStoredPath(fileUrl);
        if (target == null) {
            return;
        }
        try {
            Files.deleteIfExists(target);
        } catch (IOException ex) {
            log.warn("售后凭证文件删除失败，需人工清理: path={}", target, ex);
        }
    }

    private Path resolveStoredPath(String fileUrl) {
        if (fileUrl == null || !fileUrl.startsWith(urlPrefix + "/")) {
            return null;
        }
        Path target = baseDir.resolve(fileUrl.substring(urlPrefix.length() + 1)).normalize();
        return target.startsWith(baseDir) ? target : null;
    }

    private static String normalizePrefix(String prefix) {
        String value = prefix == null || prefix.trim().isEmpty() ? "/uploads/refund" : prefix.trim();
        if (!value.startsWith("/")) {
            value = "/" + value;
        }
        while (value.endsWith("/")) {
            value = value.substring(0, value.length() - 1);
        }
        return value;
    }
}
