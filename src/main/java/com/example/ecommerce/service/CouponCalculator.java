package com.example.ecommerce.service;

import com.example.ecommerce.dto.CartItemView;
import com.example.ecommerce.dto.CouponOptionView;
import com.example.ecommerce.entity.CouponScope;
import com.example.ecommerce.entity.CouponTemplate;
import com.example.ecommerce.entity.Product;
import com.example.ecommerce.mapper.ProductMapper;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 优惠券计算器：按购物车与适用范围计算门槛、抵扣金额。
 * 试算与下单抵扣共用，避免两处规则不一致。
 */
@Component
public class CouponCalculator {
    public static final BigDecimal ZERO = new BigDecimal("0.00");
    private static final int SCOPE_ALL = 1;
    private static final int SCOPE_PRODUCT = 2;
    private static final int SCOPE_CATEGORY = 3;

    private final ProductMapper productMapper;

    public CouponCalculator(ProductMapper productMapper) {
        this.productMapper = productMapper;
    }

    /**
     * 评估单个模板对购物车的可用性与优惠金额。
     *
     * @param categoryByProduct 商品 ID -> 类目 ID，仅类目券需要，可传空 Map
     */
    public CouponOptionView evaluate(CouponTemplate template, List<CouponScope> scopes,
                                     List<CartItemView> items,
                                     Map<Long, Integer> categoryByProduct) {
        CouponOptionView option = new CouponOptionView();
        option.setTemplateId(template.getId());
        option.setName(template.getName());
        option.setCouponType(template.getCouponType());
        option.setThresholdAmount(money(template.getThresholdAmount()));
        option.setFaceAmount(template.getDiscountAmount());
        option.setDiscountRate(template.getDiscountRate());
        option.setMaxDiscountAmount(template.getMaxDiscountAmount());
        option.setScopeType(template.getScopeType());
        option.setDescription(template.getDescription());
        option.setCalculatedDiscount(ZERO);

        BigDecimal applicableAmount = applicableAmount(template, scopes, items, categoryByProduct);
        BigDecimal threshold = money(template.getThresholdAmount());
        if (applicableAmount.compareTo(ZERO) <= 0) {
            option.setAvailable(false);
            option.setUnavailableReason("购物车中没有可用该券的商品");
            return option;
        }
        if (applicableAmount.compareTo(threshold) < 0) {
            option.setAvailable(false);
            option.setUnavailableReason("还差 ¥" + threshold.subtract(applicableAmount).toPlainString() + " 可用");
            return option;
        }
        BigDecimal discount = calculateDiscount(template, applicableAmount);
        if (discount.compareTo(ZERO) <= 0) {
            option.setAvailable(false);
            option.setUnavailableReason("优惠金额为 0");
            return option;
        }
        option.setAvailable(true);
        option.setCalculatedDiscount(discount);
        return option;
    }

    /** 类目券需要商品类目信息时批量加载 */
    public Map<Long, Integer> loadCategoryByProduct(List<CartItemView> items,
                                                    Collection<CouponTemplate> templates) {
        boolean needsCategory = templates.stream().anyMatch(template ->
                template.getScopeType() != null && template.getScopeType() == SCOPE_CATEGORY);
        if (!needsCategory) {
            return Collections.emptyMap();
        }
        Set<Long> productIds = items.stream().map(CartItemView::getProductId)
                .filter(id -> id != null).collect(Collectors.toSet());
        Map<Long, Integer> categories = new HashMap<>();
        if (productIds.isEmpty()) {
            return categories;
        }
        for (Product product : productMapper.findByIds(productIds)) {
            categories.put(product.getId(), product.getCategoryId());
        }
        return categories;
    }

    /** 按适用范围计算可参与优惠的商品金额 */
    private BigDecimal applicableAmount(CouponTemplate template, List<CouponScope> scopes,
                                        List<CartItemView> items,
                                        Map<Long, Integer> categoryByProduct) {
        int scopeType = template.getScopeType() == null ? SCOPE_ALL : template.getScopeType();
        if (scopeType == SCOPE_ALL) {
            return items.stream().map(item -> item.getSubtotal() == null ? ZERO : item.getSubtotal())
                    .reduce(ZERO, BigDecimal::add);
        }
        Set<Long> targets = scopes.stream().filter(scope -> scope.getTargetId() != null)
                .map(CouponScope::getTargetId).collect(Collectors.toCollection(HashSet::new));
        BigDecimal amount = ZERO;
        for (CartItemView item : items) {
            Long target = scopeType == SCOPE_PRODUCT ? item.getProductId()
                    : toLong(categoryByProduct.get(item.getProductId()));
            if (target != null && targets.contains(target)) {
                amount = amount.add(item.getSubtotal() == null ? ZERO : item.getSubtotal());
            }
        }
        return amount;
    }

    /** 满减券取面额与可用金额较小值；折扣券按折扣率计算并按封顶金额截断 */
    private BigDecimal calculateDiscount(CouponTemplate template, BigDecimal applicableAmount) {
        if (template.getCouponType() != null && template.getCouponType() == 2) {
            BigDecimal rate = template.getDiscountRate() == null ? BigDecimal.ONE : template.getDiscountRate();
            BigDecimal discount = applicableAmount.multiply(BigDecimal.ONE.subtract(rate))
                    .setScale(2, RoundingMode.HALF_UP);
            if (template.getMaxDiscountAmount() != null) {
                discount = discount.min(money(template.getMaxDiscountAmount()));
            }
            return discount.min(applicableAmount).max(ZERO);
        }
        return money(template.getDiscountAmount()).min(applicableAmount).max(ZERO);
    }

    private BigDecimal money(BigDecimal value) {
        return value == null ? ZERO : value.setScale(2, RoundingMode.HALF_UP);
    }

    private Long toLong(Integer value) {
        return value == null ? null : value.longValue();
    }
}
