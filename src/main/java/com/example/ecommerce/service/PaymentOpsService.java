package com.example.ecommerce.service;

import com.example.ecommerce.dto.PaymentOpsDetailView;
import com.example.ecommerce.dto.PaymentOpsView;
import com.example.ecommerce.dto.PaymentSummaryView;

import java.util.Date;
import java.util.List;

/**
 * 支付运营：异常支付单查询、人工处理标记与对账汇总。
 */
public interface PaymentOpsService {
    List<PaymentOpsView> list(Integer status, String provider, String keyword, Integer limit);

    PaymentOpsDetailView detail(String paymentNo);

    /** 将异常支付单标记为已处理（人工退款/确认无需处理等） */
    PaymentOpsView review(String paymentNo, Long operatorId, String remark);

    /** 对账汇总，时间范围为 [from, to) */
    PaymentSummaryView summary(Date from, Date to);
}
