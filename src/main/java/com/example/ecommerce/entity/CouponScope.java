package com.example.ecommerce.entity;

import java.io.Serializable;
import java.util.Date;

/** 优惠券适用范围；scopeType 2 指定商品，3 指定类目 */
public class CouponScope implements Serializable {
    private Long id;
    private Long templateId;
    private Integer scopeType;
    private Long targetId;
    private Date createTime;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public Long getTemplateId() { return templateId; }
    public void setTemplateId(Long templateId) { this.templateId = templateId; }
    public Integer getScopeType() { return scopeType; }
    public void setScopeType(Integer scopeType) { this.scopeType = scopeType; }
    public Long getTargetId() { return targetId; }
    public void setTargetId(Long targetId) { this.targetId = targetId; }
    public Date getCreateTime() { return createTime; }
    public void setCreateTime(Date createTime) { this.createTime = createTime; }
}
