package com.example.ecommerce.service.impl;

import com.example.ecommerce.common.BusinessException;
import com.example.ecommerce.dto.CartItemView;
import com.example.ecommerce.dto.CouponApplyView;
import com.example.ecommerce.dto.CouponClaimView;
import com.example.ecommerce.dto.CouponOptionView;
import com.example.ecommerce.dto.CouponTemplateCreateRequest;
import com.example.ecommerce.dto.CouponTemplateView;
import com.example.ecommerce.dto.CouponTrialRequest;
import com.example.ecommerce.dto.CouponTrialView;
import com.example.ecommerce.dto.UserCouponView;
import com.example.ecommerce.entity.CouponScope;
import com.example.ecommerce.entity.CouponTemplate;
import com.example.ecommerce.entity.UserCoupon;
import com.example.ecommerce.mapper.CouponScopeMapper;
import com.example.ecommerce.mapper.CouponTemplateMapper;
import com.example.ecommerce.mapper.UserCouponMapper;
import com.example.ecommerce.service.CartService;
import com.example.ecommerce.service.CouponCalculator;
import com.example.ecommerce.service.CouponService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collection;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
public class CouponServiceImpl implements CouponService {
    private static final BigDecimal ZERO = CouponCalculator.ZERO;

    private final CouponTemplateMapper couponTemplateMapper;
    private final CouponScopeMapper couponScopeMapper;
    private final UserCouponMapper userCouponMapper;
    private final CartService cartService;
    private final CouponCalculator couponCalculator;

    public CouponServiceImpl(CouponTemplateMapper couponTemplateMapper,
                             CouponScopeMapper couponScopeMapper,
                             UserCouponMapper userCouponMapper,
                             CartService cartService,
                             CouponCalculator couponCalculator) {
        this.couponTemplateMapper = couponTemplateMapper;
        this.couponScopeMapper = couponScopeMapper;
        this.userCouponMapper = userCouponMapper;
        this.cartService = cartService;
        this.couponCalculator = couponCalculator;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public CouponClaimView claim(Long userId, Long templateId) {
        if (userId == null) {
            throw BusinessException.unauthorized("请先登录");
        }
        if (templateId == null) {
            throw BusinessException.badRequest("请选择要领取的优惠券");
        }
        // 锁模板行，串行化同一活动的发行量与每人限领校验
        CouponTemplate template = couponTemplateMapper.findByIdForUpdate(templateId);
        if (template == null) {
            throw BusinessException.notFound("优惠券不存在");
        }
        Date now = new Date();
        if (template.getStatus() == null || template.getStatus() != 1) {
            throw BusinessException.conflict("COUPON_NOT_ACTIVE", "优惠券未开始或已停止发放");
        }
        if (template.getReceiveStartTime() != null && now.before(template.getReceiveStartTime())) {
            throw BusinessException.conflict("COUPON_NOT_STARTED", "优惠券尚未开始领取");
        }
        if (template.getReceiveEndTime() != null && !now.before(template.getReceiveEndTime())) {
            throw BusinessException.conflict("COUPON_ENDED", "优惠券领取已结束");
        }
        if (template.getIssuedQuantity() == null || template.getTotalQuantity() == null
                || template.getIssuedQuantity() >= template.getTotalQuantity()) {
            throw BusinessException.conflict("COUPON_SOLD_OUT", "优惠券已领完");
        }
        int claimed = userCouponMapper.countByTemplateIdAndUserId(templateId, userId);
        if (template.getPerUserLimit() == null || claimed >= template.getPerUserLimit()) {
            throw BusinessException.conflict("COUPON_LIMIT_REACHED", "已达到该优惠券的领取上限");
        }

        Date validStart;
        Date validEnd;
        if (template.getValidityType() != null && template.getValidityType() == 2) {
            validStart = now;
            validEnd = plusDays(now, template.getValidDays() == null ? 0 : template.getValidDays());
        } else {
            validStart = template.getValidStartTime();
            validEnd = template.getValidEndTime();
        }
        if (validStart == null || validEnd == null || !validEnd.after(now)) {
            throw BusinessException.conflict("COUPON_EXPIRED", "优惠券已过有效期");
        }
        if (couponTemplateMapper.increaseIssued(templateId) != 1) {
            throw BusinessException.conflict("COUPON_SOLD_OUT", "优惠券已领完");
        }

        UserCoupon coupon = new UserCoupon();
        coupon.setCouponNo(nextCouponNo());
        coupon.setTemplateId(templateId);
        coupon.setUserId(userId);
        coupon.setStatus(0);
        coupon.setReceiveTime(now);
        coupon.setValidStartTime(validStart);
        coupon.setValidEndTime(validEnd);
        userCouponMapper.insert(coupon);
        userCouponMapper.insertEventLog(coupon.getId(), coupon.getCouponNo(), userId, templateId,
                null, "RECEIVE", null);

        CouponClaimView view = new CouponClaimView();
        view.setUserCouponId(coupon.getId());
        view.setCouponNo(coupon.getCouponNo());
        view.setTemplateId(templateId);
        view.setName(template.getName());
        view.setValidStartTime(validStart);
        view.setValidEndTime(validEnd);
        return view;
    }

    @Override
    public List<CouponTemplateView> listAvailableTemplates(Long userId) {
        if (userId == null) {
            throw BusinessException.unauthorized("请先登录");
        }
        List<CouponTemplate> templates = couponTemplateMapper.findActiveInReceiveWindow();
        List<CouponTemplateView> result = new ArrayList<>();
        for (CouponTemplate template : templates) {
            CouponTemplateView view = CouponTemplateView.from(template);
            int issued = template.getIssuedQuantity() == null ? 0 : template.getIssuedQuantity();
            int total = template.getTotalQuantity() == null ? 0 : template.getTotalQuantity();
            int claimed = userCouponMapper.countByTemplateIdAndUserId(template.getId(), userId);
            int remaining = Math.max(total - issued, 0);
            view.setClaimedByUser(claimed);
            view.setRemainingQuantity(remaining);
            if (remaining <= 0) {
                view.setCanClaim(false);
                view.setClaimBlockedReason("已领完");
            } else if (template.getPerUserLimit() != null && claimed >= template.getPerUserLimit()) {
                view.setCanClaim(false);
                view.setClaimBlockedReason("已达领取上限");
            } else {
                view.setCanClaim(true);
            }
            result.add(view);
        }
        return result;
    }

    @Override
    public List<CouponTemplateView> listTemplates(Integer status) {
        List<CouponTemplate> templates = couponTemplateMapper.findAll(status);
        List<CouponTemplateView> result = new ArrayList<>();
        for (CouponTemplate template : templates) {
            result.add(CouponTemplateView.from(template));
        }
        return result;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public CouponTemplateView createTemplate(CouponTemplateCreateRequest request) {
        validateTemplateRequest(request);
        CouponTemplate template = new CouponTemplate();
        template.setName(request.getName().trim());
        template.setCouponType(request.getCouponType());
        template.setThresholdAmount(request.getThresholdAmount() == null
                ? ZERO : request.getThresholdAmount());
        if (request.getCouponType() == 1) {
            template.setDiscountAmount(request.getDiscountAmount());
            template.setDiscountRate(null);
            template.setMaxDiscountAmount(null);
        } else {
            template.setDiscountAmount(null);
            template.setDiscountRate(request.getDiscountRate());
            template.setMaxDiscountAmount(request.getMaxDiscountAmount());
        }
        template.setScopeType(request.getScopeType());
        template.setTotalQuantity(request.getTotalQuantity());
        template.setIssuedQuantity(0);
        template.setUsedQuantity(0);
        template.setPerUserLimit(request.getPerUserLimit());
        template.setReceiveStartTime(request.getReceiveStartTime());
        template.setReceiveEndTime(request.getReceiveEndTime());
        template.setValidityType(request.getValidityType());
        if (request.getValidityType() == 1) {
            template.setValidStartTime(request.getValidStartTime());
            template.setValidEndTime(request.getValidEndTime());
            template.setValidDays(null);
        } else {
            template.setValidStartTime(null);
            template.setValidEndTime(null);
            template.setValidDays(request.getValidDays());
        }
        template.setStatus(request.getStatus() == null ? 0 : request.getStatus());
        template.setDescription(request.getDescription());
        couponTemplateMapper.insert(template);
        return CouponTemplateView.from(couponTemplateMapper.findById(template.getId()));
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public CouponTemplateView updateTemplateStatus(Long id, Integer status) {
        if (status == null || status < 0 || status > 2) {
            throw BusinessException.badRequest("优惠券状态不合法");
        }
        CouponTemplate template = couponTemplateMapper.findById(id);
        if (template == null) {
            throw BusinessException.notFound("优惠券不存在");
        }
        couponTemplateMapper.updateStatus(id, status);
        return CouponTemplateView.from(couponTemplateMapper.findById(id));
    }

    private void validateTemplateRequest(CouponTemplateCreateRequest request) {
        if (request == null) {
            throw BusinessException.badRequest("请求参数不能为空");
        }
        int couponType = request.getCouponType() == null ? 0 : request.getCouponType();
        if (couponType == 1) {
            if (request.getDiscountAmount() == null
                    || request.getDiscountAmount().compareTo(BigDecimal.ZERO) <= 0) {
                throw BusinessException.badRequest("满减券的优惠金额必须大于 0");
            }
        } else if (couponType == 2) {
            if (request.getDiscountRate() == null
                    || request.getDiscountRate().compareTo(BigDecimal.ZERO) <= 0
                    || request.getDiscountRate().compareTo(BigDecimal.ONE) >= 0) {
                throw BusinessException.badRequest("折扣率必须在 0 到 1 之间，例如 0.9 表示 9 折");
            }
            if (request.getMaxDiscountAmount() != null
                    && request.getMaxDiscountAmount().compareTo(BigDecimal.ZERO) <= 0) {
                throw BusinessException.badRequest("最高优惠金额必须大于 0");
            }
        } else {
            throw BusinessException.badRequest("优惠券类型不合法");
        }
        if (request.getScopeType() == null || request.getScopeType() != 1) {
            throw BusinessException.badRequest("当前管理端仅支持创建全场券");
        }
        if (request.getTotalQuantity() == null || request.getTotalQuantity() <= 0) {
            throw BusinessException.badRequest("发行总量必须大于 0");
        }
        if (request.getPerUserLimit() == null || request.getPerUserLimit() <= 0) {
            throw BusinessException.badRequest("每人限领数量必须大于 0");
        }
        if (request.getReceiveStartTime() == null || request.getReceiveEndTime() == null
                || !request.getReceiveStartTime().before(request.getReceiveEndTime())) {
            throw BusinessException.badRequest("领取开始时间必须早于结束时间");
        }
        int validityType = request.getValidityType() == null ? 0 : request.getValidityType();
        if (validityType == 1) {
            if (request.getValidStartTime() == null || request.getValidEndTime() == null
                    || !request.getValidStartTime().before(request.getValidEndTime())) {
                throw BusinessException.badRequest("固定有效期的开始时间必须早于结束时间");
            }
        } else if (validityType == 2) {
            if (request.getValidDays() == null || request.getValidDays() <= 0) {
                throw BusinessException.badRequest("领取后有效天数必须大于 0");
            }
        } else {
            throw BusinessException.badRequest("有效期类型不合法");
        }
    }

    @Override
    public List<UserCouponView> listMine(Long userId, Integer status) {
        if (userId == null) {
            throw BusinessException.unauthorized("请先登录");
        }
        List<UserCouponView> coupons = userCouponMapper.findDetailByUserId(userId);
        Date now = new Date();
        List<UserCouponView> result = new ArrayList<>();
        for (UserCouponView coupon : coupons) {
            // 未使用但已过有效期的券在展示层视为已过期，不依赖定时任务
            if (coupon.getStatus() != null && coupon.getStatus() == 0
                    && (coupon.getValidEndTime() == null || !coupon.getValidEndTime().after(now))) {
                coupon.setStatus(3);
            }
            if (status == null || status.equals(coupon.getStatus())) {
                result.add(coupon);
            }
        }
        return result;
    }

    @Override
    public CouponTrialView trial(Long userId, CouponTrialRequest request) {
        if (request == null) {
            throw BusinessException.badRequest("请求参数不能为空");
        }
        List<CartItemView> items = cartService.getCheckoutItems(userId, request.getCartIds());
        BigDecimal goodsAmount = ZERO;
        for (CartItemView item : items) {
            if (!item.isAvailable()) {
                throw BusinessException.conflict("CART_ITEM_UNAVAILABLE",
                        (item.getProductName() == null ? "所选商品" : item.getProductName())
                                + "：" + item.getUnavailableReason());
            }
            goodsAmount = goodsAmount.add(item.getSubtotal() == null ? ZERO : item.getSubtotal());
        }

        List<UserCoupon> userCoupons = userCouponMapper.findAvailableByUserId(userId);
        Map<Long, CouponTemplate> templates = loadTemplates(userCoupons);
        Map<Long, List<CouponScope>> scopes = loadScopes(templates.keySet());
        Map<Long, Integer> categoryByProduct =
                couponCalculator.loadCategoryByProduct(items, templates.values());

        List<CouponOptionView> options = new ArrayList<>();
        Long bestCouponId = null;
        BigDecimal bestDiscount = ZERO;
        for (UserCoupon userCoupon : userCoupons) {
            CouponOptionView option = buildOption(userCoupon, templates.get(userCoupon.getTemplateId()),
                    items, scopes, categoryByProduct);
            options.add(option);
            if (option.isAvailable() && option.getCalculatedDiscount().compareTo(bestDiscount) > 0) {
                bestCouponId = userCoupon.getId();
                bestDiscount = option.getCalculatedDiscount();
            }
        }

        Long selectedCouponId = bestCouponId;
        BigDecimal selectedDiscount = bestDiscount;
        if (request.getUserCouponId() != null) {
            CouponOptionView requested = findOption(options, request.getUserCouponId());
            if (requested == null) {
                throw BusinessException.notFound("优惠券不存在、不属于当前用户或已失效");
            }
            if (!requested.isAvailable()) {
                throw BusinessException.conflict("COUPON_NOT_USABLE", requested.getUnavailableReason());
            }
            selectedCouponId = requested.getUserCouponId();
            selectedDiscount = requested.getCalculatedDiscount();
        }

        CouponTrialView view = new CouponTrialView();
        view.setGoodsAmount(goodsAmount);
        view.setDiscountAmount(selectedDiscount);
        view.setPayableAmount(goodsAmount.subtract(selectedDiscount).max(ZERO));
        view.setBestCouponId(bestCouponId);
        view.setSelectedCouponId(selectedCouponId);
        view.setCoupons(options);
        return view;
    }

    @Override
    public CouponApplyView validateForOrder(Long userId, Long userCouponId, List<CartItemView> items) {
        // 锁用户券行，避免同一张券被并发下单占用
        UserCoupon userCoupon = userCouponMapper.findByIdAndUserIdForUpdate(userCouponId, userId);
        if (userCoupon == null) {
            throw BusinessException.notFound("优惠券不存在或不属于当前用户");
        }
        Date now = new Date();
        if (userCoupon.getStatus() == null || userCoupon.getStatus() != 0) {
            throw BusinessException.conflict("COUPON_NOT_USABLE", "优惠券已使用、已锁定或已失效");
        }
        if (userCoupon.getValidStartTime() != null && now.before(userCoupon.getValidStartTime())) {
            throw BusinessException.conflict("COUPON_NOT_USABLE", "优惠券尚未生效");
        }
        if (userCoupon.getValidEndTime() == null || !now.before(userCoupon.getValidEndTime())) {
            throw BusinessException.conflict("COUPON_NOT_USABLE", "优惠券已过期");
        }
        CouponTemplate template = couponTemplateMapper.findById(userCoupon.getTemplateId());
        if (template == null) {
            throw BusinessException.conflict("COUPON_NOT_USABLE", "优惠券已失效");
        }
        List<CouponScope> scopes = couponScopeMapper.findByTemplateId(template.getId());
        Map<Long, Integer> categoryByProduct =
                couponCalculator.loadCategoryByProduct(items, Collections.singletonList(template));
        CouponOptionView option = couponCalculator.evaluate(template, scopes, items, categoryByProduct);
        if (!option.isAvailable()) {
            throw BusinessException.conflict("COUPON_NOT_USABLE", option.getUnavailableReason());
        }

        CouponApplyView view = new CouponApplyView();
        view.setUserCouponId(userCoupon.getId());
        view.setCouponNo(userCoupon.getCouponNo());
        view.setDiscountAmount(option.getCalculatedDiscount());
        view.setApplicableProductIds(resolveApplicableProductIds(template, scopes, items, categoryByProduct));
        return view;
    }

    /** 与 CouponCalculator 的适用范围判断保持一致，供订单明细优惠分摊使用 */
    private Set<Long> resolveApplicableProductIds(CouponTemplate template, List<CouponScope> scopes,
                                                  List<CartItemView> items,
                                                  Map<Long, Integer> categoryByProduct) {
        Set<Long> result = new java.util.HashSet<>();
        int scopeType = template.getScopeType() == null ? 1 : template.getScopeType();
        if (scopeType == 1) {
            for (CartItemView item : items) {
                if (item.getProductId() != null) {
                    result.add(item.getProductId());
                }
            }
            return result;
        }
        Set<Long> targets = scopes.stream().map(CouponScope::getTargetId)
                .filter(java.util.Objects::nonNull)
                .collect(Collectors.toSet());
        for (CartItemView item : items) {
            if (item.getProductId() == null) {
                continue;
            }
            Long target = scopeType == 2 ? item.getProductId()
                    : (categoryByProduct.get(item.getProductId()) == null ? null
                    : categoryByProduct.get(item.getProductId()).longValue());
            if (target != null && targets.contains(target)) {
                result.add(item.getProductId());
            }
        }
        return result;
    }

    @Override
    public void lockCouponForOrder(Long userCouponId, Long orderId, BigDecimal discountAmount) {
        if (userCouponMapper.lockForOrder(userCouponId, orderId, discountAmount) != 1) {
            throw BusinessException.conflict("COUPON_NOT_USABLE", "优惠券状态已变化，请重新下单");
        }
        UserCoupon coupon = userCouponMapper.findById(userCouponId);
        if (coupon != null) {
            userCouponMapper.insertEventLog(coupon.getId(), coupon.getCouponNo(), coupon.getUserId(),
                    coupon.getTemplateId(), orderId, "LOCK", "下单锁定");
        }
    }

    @Override
    public void redeemForOrder(Long orderId) {
        UserCoupon coupon = userCouponMapper.findByOrderIdAndStatusForUpdate(orderId, 1);
        if (coupon == null) {
            return;
        }
        if (userCouponMapper.markUsed(coupon.getId()) != 1) {
            return;
        }
        couponTemplateMapper.increaseUsed(coupon.getTemplateId());
        userCouponMapper.insertEventLog(coupon.getId(), coupon.getCouponNo(), coupon.getUserId(),
                coupon.getTemplateId(), orderId, "USE", "支付成功核销");
    }

    @Override
    public void releaseForOrder(Long orderId) {
        UserCoupon coupon = userCouponMapper.findByOrderIdAndStatusForUpdate(orderId, 1);
        if (coupon == null) {
            return;
        }
        if (userCouponMapper.release(coupon.getId()) != 1) {
            return;
        }
        userCouponMapper.insertEventLog(coupon.getId(), coupon.getCouponNo(), coupon.getUserId(),
                coupon.getTemplateId(), orderId, "RELEASE", "订单关闭释放");
    }

    @Override
    public void returnForRefund(Long orderId) {
        UserCoupon coupon = userCouponMapper.findByOrderIdAndStatusForUpdate(orderId, 2);
        if (coupon == null) {
            return;
        }
        Date now = new Date();
        boolean expired = coupon.getValidEndTime() == null || !coupon.getValidEndTime().after(now);
        int targetStatus = expired ? 3 : 0;
        if (userCouponMapper.returnForRefund(coupon.getId(), targetStatus) != 1) {
            return;
        }
        couponTemplateMapper.decreaseUsed(coupon.getTemplateId());
        userCouponMapper.insertEventLog(coupon.getId(), coupon.getCouponNo(), coupon.getUserId(),
                coupon.getTemplateId(), orderId, expired ? "EXPIRE" : "RELEASE",
                expired ? "全额退款退券时已过期" : "全额退款退券");
    }

    private CouponOptionView buildOption(UserCoupon userCoupon, CouponTemplate template,
                                         List<CartItemView> items,
                                         Map<Long, List<CouponScope>> scopes,
                                         Map<Long, Integer> categoryByProduct) {
        CouponOptionView option;
        if (template == null) {
            option = new CouponOptionView();
            option.setTemplateId(userCoupon.getTemplateId());
            option.setCalculatedDiscount(ZERO);
            option.setAvailable(false);
            option.setUnavailableReason("优惠券已失效");
        } else {
            option = couponCalculator.evaluate(template,
                    scopes.getOrDefault(template.getId(), Collections.emptyList()),
                    items, categoryByProduct);
        }
        option.setUserCouponId(userCoupon.getId());
        option.setValidStartTime(userCoupon.getValidStartTime());
        option.setValidEndTime(userCoupon.getValidEndTime());
        return option;
    }

    private Map<Long, CouponTemplate> loadTemplates(List<UserCoupon> userCoupons) {
        Set<Long> templateIds = userCoupons.stream().map(UserCoupon::getTemplateId)
                .filter(id -> id != null).collect(Collectors.toSet());
        Map<Long, CouponTemplate> templates = new HashMap<>();
        if (templateIds.isEmpty()) {
            return templates;
        }
        for (CouponTemplate template : couponTemplateMapper.findByIds(templateIds)) {
            templates.put(template.getId(), template);
        }
        return templates;
    }

    private Map<Long, List<CouponScope>> loadScopes(Collection<Long> templateIds) {
        Map<Long, List<CouponScope>> scopes = new HashMap<>();
        if (templateIds.isEmpty()) {
            return scopes;
        }
        for (CouponScope scope : couponScopeMapper.findByTemplateIds(templateIds)) {
            scopes.computeIfAbsent(scope.getTemplateId(), key -> new ArrayList<>()).add(scope);
        }
        return scopes;
    }

    private CouponOptionView findOption(List<CouponOptionView> options, Long userCouponId) {
        for (CouponOptionView option : options) {
            if (userCouponId.equals(option.getUserCouponId())) {
                return option;
            }
        }
        return null;
    }

    private String nextCouponNo() {
        return "CP" + System.currentTimeMillis()
                + UUID.randomUUID().toString().replace("-", "").substring(0, 8).toUpperCase();
    }

    private Date plusDays(Date time, int days) {
        Calendar calendar = Calendar.getInstance();
        calendar.setTime(time);
        calendar.add(Calendar.DAY_OF_MONTH, days);
        return calendar.getTime();
    }
}
