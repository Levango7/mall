package com.example.ecommerce.payment;

/**
 * 支付渠道抽象。订单进入"已支付"只能由支付回调或服务端查单结果驱动。
 */
public interface PaymentGateway {
    /** 渠道标识：ALIPAY / WECHAT / DOUYIN / MOCK */
    String provider();

    /** 期望的 app_id，用于回调身份校验 */
    String appId();

    /** 普通商户号；支付宝/模拟渠道无此概念时返回 null。 */
    default String mchId() { return null; }

    /** 支付宝/模拟渠道的同步回跳需要验签；微信/抖音回跳无签名，只允许触发服务端查单。 */
    default boolean verifyReturnSignature(java.util.Map<String, String> params) { return false; }

    /** 发起支付，返回跳转地址或自动提交表单 */
    PaymentLaunchResult launch(PaymentLaunchCommand command);

    /** 服务端主动查单兜底 */
    PaymentQueryResult query(String paymentNo);

    /** 发起退款；同一 refundNo 重复调用必须幂等 */
    RefundResult refund(RefundCommand command);

    /** 查询单笔退款结果，用于渠道超时后的补偿核对 */
    RefundQueryResult queryRefund(String paymentNo, String refundNo);

    /** 解析并验签/解密原始通知；实现不得把未验签数据交给业务层。 */
    ChannelNotification parseNotification(PaymentNotification notification);
}
