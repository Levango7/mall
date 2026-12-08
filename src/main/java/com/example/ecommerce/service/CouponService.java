package com.example.ecommerce.service;

import com.example.ecommerce.dto.CartItemView;
import com.example.ecommerce.dto.CouponApplyView;
import com.example.ecommerce.dto.CouponClaimView;
import com.example.ecommerce.dto.CouponTemplateCreateRequest;
import com.example.ecommerce.dto.CouponTemplateView;
import com.example.ecommerce.dto.CouponTrialRequest;
import com.example.ecommerce.dto.CouponTrialView;
import com.example.ecommerce.dto.UserCouponView;

import java.math.BigDecimal;
import java.util.List;

public interface CouponService {
    /** 领券中心：当前可领取的优惠券模板，并标记当前用户领取状态 */
    List<CouponTemplateView> listAvailableTemplates(Long userId);

    /** 管理端：优惠券模板列表；status 为空返回全部 */
    List<CouponTemplateView> listTemplates(Integer status);

    /** 管理端：创建优惠券模板 */
    CouponTemplateView createTemplate(CouponTemplateCreateRequest request);

    /** 管理端：启用、停用或转草稿 */
    CouponTemplateView updateTemplateStatus(Long id, Integer status);

    /** 领取优惠券 */
    CouponClaimView claim(Long userId, Long templateId);

    /** 我的优惠券列表；status 为空返回全部，0 未使用、1 锁定、2 已用、3 过期、4 作废 */
    List<UserCouponView> listMine(Long userId, Integer status);

    /** 按购物车试算优惠金额与可用券；不落库、不锁券 */
    CouponTrialView trial(Long userId, CouponTrialRequest request);

    /**
     * 下单前校验并锁定用户券行（FOR UPDATE），返回抵扣金额与券号。
     * 仅供订单事务调用，不修改券状态。
     */
    CouponApplyView validateForOrder(Long userId, Long userCouponId, List<CartItemView> items);

    /** 订单创建后把优惠券置为已锁定并绑定订单，同时记录 LOCK 事件 */
    void lockCouponForOrder(Long userCouponId, Long orderId, BigDecimal discountAmount);

    /** 支付成功后核销该订单使用的优惠券 */
    void redeemForOrder(Long orderId);

    /** 取消订单或超时关单后释放该订单锁定的优惠券 */
    void releaseForOrder(Long orderId);

    /** 全额退款后返还该订单已核销的优惠券；过期券置为已过期 */
    void returnForRefund(Long orderId);
}
