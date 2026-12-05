package com.example.ecommerce.service;

import com.example.ecommerce.dto.RefundApplyRequest;
import com.example.ecommerce.dto.RefundView;

import java.util.List;

public interface RefundService {
    /** 买家对已付款订单申请整单全额退款 */
    RefundView apply(Long userId, RefundApplyRequest request);

    /** 管理员审批通过并调用渠道退款 */
    RefundView approve(String refundNo, String remark);

    /** 管理员拒绝退款申请 */
    RefundView reject(String refundNo, String remark);

    /** 管理员主动查询渠道退款结果，用于退款中超时补偿 */
    RefundView sync(String refundNo);

    /** 买家撤回待审批的退款申请 */
    RefundView cancel(Long userId, String refundNo);

    List<RefundView> list(Long userId, boolean admin);

    RefundView detail(Long userId, boolean admin, String refundNo);
}
