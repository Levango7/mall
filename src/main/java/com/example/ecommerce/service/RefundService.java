package com.example.ecommerce.service;

import com.example.ecommerce.dto.RefundApplyRequest;
import com.example.ecommerce.dto.RefundAuditLogView;
import com.example.ecommerce.dto.RefundQuoteView;
import com.example.ecommerce.dto.RefundReturnShipRequest;
import com.example.ecommerce.dto.RefundableOrderView;
import com.example.ecommerce.dto.RefundView;
import com.example.ecommerce.payment.ChannelNotification;

import java.util.List;

public interface RefundService {
    /** 买家对已付款订单申请整单全额退款 */
    RefundView apply(Long userId, RefundApplyRequest request);

    /** 订单售后资格与可退明细 */
    RefundableOrderView refundable(Long userId, Long orderId);

    /** 明细退款试算，不写库、不占用数量 */
    RefundQuoteView quote(Long userId, RefundApplyRequest request);

    /** 买家填写退货物流 */
    RefundView returnShip(Long userId, String refundNo, RefundReturnShipRequest request);

    /** 管理员确认收到退货，随后进入渠道退款 */
    RefundView confirmReturnReceipt(String refundNo, Long operatorId, String remark);

    /** 管理员审批通过并调用渠道退款 */
    RefundView approve(String refundNo, Long operatorId, String remark);

    /** 管理员拒绝退款申请 */
    RefundView reject(String refundNo, Long operatorId, String remark);

    /** 管理员主动查询渠道退款结果，用于退款中超时补偿 */
    RefundView sync(String refundNo);

    /** 处理已验签解密的退款事件，重复通知幂等。 */
    void handleRefundNotification(ChannelNotification notification);

    /** 买家撤回待审批的退款申请 */
    RefundView cancel(Long userId, String refundNo);

    /** 买家申请平台介入售后争议 */
    RefundView requestPlatformIntervention(Long userId, String refundNo, String reason);

    List<RefundView> list(Long userId, boolean admin);

    RefundView detail(Long userId, boolean admin, String refundNo);

    /** 售后操作时间线；买家只能查看自己的售后单 */
    List<RefundAuditLogView> auditLogs(Long userId, boolean admin, String refundNo);
}
