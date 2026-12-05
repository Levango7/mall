package com.example.ecommerce.payment;

import java.util.Map;

/**
 * 支付渠道抽象。订单进入"已支付"只能由支付回调或服务端查单结果驱动。
 */
public interface PaymentGateway {
    /** 渠道标识：ALIPAY / MOCK */
    String provider();

    /** 期望的 app_id，用于回调参数校验 */
    String appId();

    /** 发起支付，返回跳转地址或自动提交表单 */
    PaymentLaunchResult launch(PaymentLaunchCommand command);

    /** 服务端主动查单兜底 */
    PaymentQueryResult query(String paymentNo);

    /** 发起退款；同一 refundNo 重复调用必须幂等 */
    RefundResult refund(RefundCommand command);

    /** 查询单笔退款结果，用于渠道超时后的补偿核对 */
    RefundQueryResult queryRefund(String paymentNo, String refundNo);

    /** 回调验签；实现必须对传入参数做副本，避免验签方法原地修改调用方数据 */
    boolean verifySignature(Map<String, String> params);
}
