package com.example.ecommerce.dto;

import com.example.ecommerce.entity.RefundAttachment;

import java.util.Date;

/** 售后凭证展示视图 */
public class RefundAttachmentView {
    private Long id;
    private Long refundId;
    private String fileName;
    private String fileUrl;
    private String fileType;
    private Long fileSize;
    private Integer uploaderRole;
    private String uploaderRoleText;
    private Date createTime;

    public static RefundAttachmentView from(RefundAttachment attachment, String refundNo) {
        RefundAttachmentView view = new RefundAttachmentView();
        view.id = attachment.getId();
        view.refundId = attachment.getRefundId();
        view.fileName = attachment.getFileName();
        // 凭证统一经鉴权接口读取，不再暴露可匿名访问的静态文件地址
        view.fileUrl = "api/refund/" + refundNo + "/attachments/" + attachment.getId() + "/file";
        view.fileType = attachment.getFileType();
        view.fileSize = attachment.getFileSize();
        view.uploaderRole = attachment.getUploaderRole();
        view.uploaderRoleText = attachment.getUploaderRole() != null
                && attachment.getUploaderRole() == 1 ? "管理员" : "买家";
        view.createTime = attachment.getCreateTime();
        return view;
    }

    public Long getId() { return id; }
    public Long getRefundId() { return refundId; }
    public String getFileName() { return fileName; }
    public String getFileUrl() { return fileUrl; }
    public String getFileType() { return fileType; }
    public Long getFileSize() { return fileSize; }
    public Integer getUploaderRole() { return uploaderRole; }
    public String getUploaderRoleText() { return uploaderRoleText; }
    public Date getCreateTime() { return createTime; }
}
