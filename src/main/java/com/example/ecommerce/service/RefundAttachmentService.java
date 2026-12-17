package com.example.ecommerce.service;

import com.example.ecommerce.dto.RefundAttachmentView;
import org.springframework.core.io.Resource;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;

/** 售后凭证：买家上传申请凭证，买家/管理员查看 */
public interface RefundAttachmentService {
    /** 上传凭证；仅待审批的售后单可维护，单个售后最多 5 个 */
    RefundAttachmentView upload(Long userId, boolean admin, String refundNo, MultipartFile file);

    /** 查看凭证列表；买家只能看自己的售后单 */
    List<RefundAttachmentView> list(Long userId, boolean admin, String refundNo);

    /** 经鉴权读取凭证文件；买家只能读取自己的售后单 */
    AttachmentContent download(Long userId, boolean admin, String refundNo, Long attachmentId);

    /** 删除凭证；买家仅待审批时可删，管理员可清理任意状态 */
    void delete(Long userId, boolean admin, String refundNo, Long attachmentId);

    record AttachmentContent(String fileName, String contentType, long contentLength, Resource resource) {
    }
}
