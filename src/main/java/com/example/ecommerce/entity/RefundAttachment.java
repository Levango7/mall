package com.example.ecommerce.entity;

import java.io.Serializable;
import java.util.Date;

/** 售后凭证/举证文件元数据，文件本身由静态目录或对象存储承载 */
public class RefundAttachment implements Serializable {
    private Long id;
    private Long refundId;
    private String fileName;
    private String fileUrl;
    private String fileType; // 小写扩展名：jpg/jpeg/png/webp/pdf
    private Long fileSize; // 字节
    private Long uploaderId;
    private Integer uploaderRole; // 0 买家，1 管理员
    private Date createTime;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public Long getRefundId() { return refundId; }
    public void setRefundId(Long refundId) { this.refundId = refundId; }
    public String getFileName() { return fileName; }
    public void setFileName(String fileName) { this.fileName = fileName; }
    public String getFileUrl() { return fileUrl; }
    public void setFileUrl(String fileUrl) { this.fileUrl = fileUrl; }
    public String getFileType() { return fileType; }
    public void setFileType(String fileType) { this.fileType = fileType; }
    public Long getFileSize() { return fileSize; }
    public void setFileSize(Long fileSize) { this.fileSize = fileSize; }
    public Long getUploaderId() { return uploaderId; }
    public void setUploaderId(Long uploaderId) { this.uploaderId = uploaderId; }
    public Integer getUploaderRole() { return uploaderRole; }
    public void setUploaderRole(Integer uploaderRole) { this.uploaderRole = uploaderRole; }
    public Date getCreateTime() { return createTime; }
    public void setCreateTime(Date createTime) { this.createTime = createTime; }
}
