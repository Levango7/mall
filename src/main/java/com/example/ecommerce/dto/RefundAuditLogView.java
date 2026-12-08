package com.example.ecommerce.dto;

import com.example.ecommerce.entity.RefundAuditLog;

import java.util.Date;

/** 售后操作时间线展示视图 */
public class RefundAuditLogView {
    private Long id;
    private String action;
    private String actionText;
    private Integer fromStatus;
    private String fromStatusText;
    private Integer toStatus;
    private String toStatusText;
    private Long operatorId;
    private Integer operatorRole;
    private String operatorRoleText;
    private String remark;
    private Date createTime;

    public static RefundAuditLogView from(RefundAuditLog log) {
        RefundAuditLogView view = new RefundAuditLogView();
        view.id = log.getId();
        view.action = log.getAction();
        view.actionText = RefundAuditAction.textOf(log.getAction());
        view.fromStatus = log.getFromStatus();
        view.fromStatusText = log.getFromStatus() == null ? null : RefundStatus.textOf(log.getFromStatus());
        view.toStatus = log.getToStatus();
        view.toStatusText = log.getToStatus() == null ? null : RefundStatus.textOf(log.getToStatus());
        view.operatorId = log.getOperatorId();
        view.operatorRole = log.getOperatorRole();
        view.operatorRoleText = roleText(log.getOperatorRole());
        view.remark = log.getRemark();
        view.createTime = log.getCreateTime();
        return view;
    }

    private static String roleText(Integer role) {
        if (role == null) {
            return "系统";
        }
        switch (role) {
            case 0: return "买家";
            case 1: return "管理员";
            default: return "系统";
        }
    }

    public Long getId() { return id; }
    public String getAction() { return action; }
    public String getActionText() { return actionText; }
    public Integer getFromStatus() { return fromStatus; }
    public String getFromStatusText() { return fromStatusText; }
    public Integer getToStatus() { return toStatus; }
    public String getToStatusText() { return toStatusText; }
    public Long getOperatorId() { return operatorId; }
    public Integer getOperatorRole() { return operatorRole; }
    public String getOperatorRoleText() { return operatorRoleText; }
    public String getRemark() { return remark; }
    public Date getCreateTime() { return createTime; }
}
