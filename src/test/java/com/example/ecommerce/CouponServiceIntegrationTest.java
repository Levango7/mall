package com.example.ecommerce;

import com.example.ecommerce.common.BusinessException;
import com.example.ecommerce.dto.CouponClaimView;
import com.example.ecommerce.dto.CouponOptionView;
import com.example.ecommerce.dto.CouponTrialRequest;
import com.example.ecommerce.dto.CouponTrialView;
import com.example.ecommerce.entity.User;
import com.example.ecommerce.mapper.UserMapper;
import com.example.ecommerce.service.CartService;
import com.example.ecommerce.service.CouponService;
import com.example.ecommerce.service.UserService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
class CouponServiceIntegrationTest {
    private static final long PRODUCT_A = 1000L;
    private static final long PRODUCT_B = 1001L;

    @Autowired private CouponService couponService;
    @Autowired private CartService cartService;
    @Autowired private UserService userService;
    @Autowired private UserMapper userMapper;
    @Autowired private JdbcTemplate jdbcTemplate;

    private Long skuA;
    private Long skuB;

    @BeforeEach
    void setUp() {
        jdbcTemplate.execute("TRUNCATE TABLE coupon_event_log, user_coupon, coupon_scope, coupon_template,"
                + " product_sku_spec, product_sku, product_spec_value, product_spec,"
                + " payment_notify_log, payment, refund, order_item, \"order\", cart, \"user\""
                + " RESTART IDENTITY CASCADE");
        jdbcTemplate.update("DELETE FROM product WHERE id IN (?, ?)", PRODUCT_A, PRODUCT_B);
        seedSkuProducts();
    }

    /** 清理本次测试创建的 SKU 商品，避免影响依赖 product 清理的其他用例 */
    @AfterEach
    void tearDown() {
        jdbcTemplate.execute("TRUNCATE TABLE product_sku_spec, product_sku, product_spec_value, product_spec"
                + " RESTART IDENTITY CASCADE");
        jdbcTemplate.update("DELETE FROM product WHERE id IN (?, ?)", PRODUCT_A, PRODUCT_B);
    }

    @Test
    void claimCreatesUserCouponAndEventLogWithValidDays() {
        User user = createUser("coupon-claim-user");
        long templateId = insertTemplate("新客 7 天券", 1, "0.00", "10.00", null, null,
                1, 5, 2, 2, null, null, 7);

        CouponClaimView first = couponService.claim(user.getId(), templateId);
        assertThat(first.getCouponNo()).startsWith("CP");
        assertThat(first.getName()).isEqualTo("新客 7 天券");
        assertThat(first.getValidEndTime().getTime() - first.getValidStartTime().getTime())
                .isGreaterThanOrEqualTo(7L * 24 * 3600 * 1000 - 5000);
        assertThat(issuedQuantity(templateId)).isEqualTo(1);
        assertThat(count("SELECT COUNT(*) FROM user_coupon WHERE status = 0")).isEqualTo(1);
        assertThat(count("SELECT COUNT(*) FROM coupon_event_log WHERE action = 'RECEIVE'")).isEqualTo(1);

        couponService.claim(user.getId(), templateId);
        assertThat(issuedQuantity(templateId)).isEqualTo(2);

        assertThatThrownBy(() -> couponService.claim(user.getId(), templateId))
                .isInstanceOfSatisfying(BusinessException.class,
                        ex -> assertThat(ex.getCode()).isEqualTo("COUPON_LIMIT_REACHED"));
    }

    @Test
    void claimRejectsInactiveSoldOutAndNotStarted() {
        User user = createUser("coupon-claim-reject-user");
        long inactive = insertTemplate("未开始活动", 1, "0.00", "10.00", null, null,
                1, 10, 1, 1, nowOffset(-3600_000L), nowOffset(86400_000L), null);
        jdbcTemplate.update("UPDATE coupon_template SET status = 0 WHERE id = ?", inactive);
        assertThatThrownBy(() -> couponService.claim(user.getId(), inactive))
                .isInstanceOfSatisfying(BusinessException.class,
                        ex -> assertThat(ex.getCode()).isEqualTo("COUPON_NOT_ACTIVE"));

        long soldOut = insertTemplate("已领完", 1, "0.00", "10.00", null, null,
                1, 1, 1, 1, nowOffset(-3600_000L), nowOffset(86400_000L), null);
        jdbcTemplate.update("UPDATE coupon_template SET issued_quantity = 1 WHERE id = ?", soldOut);
        assertThatThrownBy(() -> couponService.claim(user.getId(), soldOut))
                .isInstanceOfSatisfying(BusinessException.class,
                        ex -> assertThat(ex.getCode()).isEqualTo("COUPON_SOLD_OUT"));

        long notStarted = insertTemplate("未开始领取", 1, "0.00", "10.00", null, null,
                1, 10, 1, 1, nowOffset(-3600_000L), nowOffset(86400_000L), null);
        jdbcTemplate.update("UPDATE coupon_template SET receive_start_time = CURRENT_TIMESTAMP + INTERVAL '1 hour',"
                + " receive_end_time = CURRENT_TIMESTAMP + INTERVAL '2 hours' WHERE id = ?", notStarted);
        assertThatThrownBy(() -> couponService.claim(user.getId(), notStarted))
                .isInstanceOfSatisfying(BusinessException.class,
                        ex -> assertThat(ex.getCode()).isEqualTo("COUPON_NOT_STARTED"));
    }

    @Test
    void trialComputesSkuAwareAmountsAndBestCoupon() {
        User user = createUser("coupon-trial-user");
        List<Long> cartIds = prepareCart(user);
        long fullScope = insertTemplate("满 150 减 30", 1, "150.00", "30.00", null, null,
                1, 100, 2, 1, nowOffset(-3600_000L), nowOffset(86400_000L), null);
        long productScope = insertTemplate("指定商品满 100 减 20", 1, "100.00", "20.00", null, null,
                2, 100, 2, 1, nowOffset(-3600_000L), nowOffset(86400_000L), null);
        insertScope(productScope, 2, PRODUCT_A);
        Long fullCouponId = couponService.claim(user.getId(), fullScope).getUserCouponId();
        Long productCouponId = couponService.claim(user.getId(), productScope).getUserCouponId();

        CouponTrialView trial = couponService.trial(user.getId(), trialRequest(cartIds, null));
        assertThat(trial.getGoodsAmount()).isEqualByComparingTo("150.00");
        assertThat(trial.getCoupons()).hasSize(2);
        assertThat(trial.getBestCouponId()).isEqualTo(fullCouponId);
        assertThat(trial.getSelectedCouponId()).isEqualTo(fullCouponId);
        assertThat(trial.getDiscountAmount()).isEqualByComparingTo("30.00");
        assertThat(trial.getPayableAmount()).isEqualByComparingTo("120.00");

        CouponTrialView selected = couponService.trial(user.getId(),
                trialRequest(cartIds, productCouponId));
        assertThat(selected.getBestCouponId()).isEqualTo(fullCouponId);
        assertThat(selected.getSelectedCouponId()).isEqualTo(productCouponId);
        assertThat(selected.getDiscountAmount()).isEqualByComparingTo("20.00");
        assertThat(selected.getPayableAmount()).isEqualByComparingTo("130.00");
    }

    @Test
    void trialScopesProductAndCategoryAmounts() {
        User user = createUser("coupon-scope-user");
        List<Long> cartIds = prepareCart(user);
        long productScope = insertTemplate("商品 B 满 100 减 50", 1, "100.00", "50.00", null, null,
                2, 100, 2, 1, nowOffset(-3600_000L), nowOffset(86400_000L), null);
        insertScope(productScope, 2, PRODUCT_B);
        long categoryScope = insertTemplate("类目满 20 减 5", 1, "20.00", "5.00", null, null,
                3, 100, 2, 1, nowOffset(-3600_000L), nowOffset(86400_000L), null);
        insertScope(categoryScope, 3, 200L);
        Long productCouponId = couponService.claim(user.getId(), productScope).getUserCouponId();
        Long categoryCouponId = couponService.claim(user.getId(), categoryScope).getUserCouponId();

        CouponTrialView trial = couponService.trial(user.getId(), trialRequest(cartIds, null));
        assertThat(trial.getGoodsAmount()).isEqualByComparingTo("150.00");

        CouponOptionView productOption = findOption(trial, productCouponId);
        assertThat(productOption.isAvailable()).isFalse();
        assertThat(productOption.getUnavailableReason()).contains("还差");

        CouponOptionView categoryOption = findOption(trial, categoryCouponId);
        assertThat(categoryOption.isAvailable()).isTrue();
        assertThat(categoryOption.getCalculatedDiscount()).isEqualByComparingTo("5.00");
        assertThat(trial.getBestCouponId()).isEqualTo(categoryCouponId);
        assertThat(trial.getDiscountAmount()).isEqualByComparingTo("5.00");
    }

    @Test
    void trialCapsDiscountCoupon() {
        User user = createUser("coupon-rate-user");
        List<Long> cartIds = prepareCart(user);
        long rateTemplate = insertTemplate("8 折封顶 5 元", 2, "0.00", null, "0.8000", "5.00",
                1, 100, 2, 1, nowOffset(-3600_000L), nowOffset(86400_000L), null);
        Long couponId = couponService.claim(user.getId(), rateTemplate).getUserCouponId();

        CouponTrialView trial = couponService.trial(user.getId(), trialRequest(cartIds, null));
        assertThat(trial.getBestCouponId()).isEqualTo(couponId);
        assertThat(trial.getDiscountAmount()).isEqualByComparingTo("5.00");
        assertThat(trial.getPayableAmount()).isEqualByComparingTo("145.00");
    }

    @Test
    void trialRejectsUnusableOrUnknownSelectedCoupon() {
        User user = createUser("coupon-invalid-select-user");
        List<Long> cartIds = prepareCart(user);
        long productScope = insertTemplate("商品 B 满 100 减 50", 1, "100.00", "50.00", null, null,
                2, 100, 2, 1, nowOffset(-3600_000L), nowOffset(86400_000L), null);
        insertScope(productScope, 2, PRODUCT_B);
        Long couponId = couponService.claim(user.getId(), productScope).getUserCouponId();

        assertThatThrownBy(() -> couponService.trial(user.getId(), trialRequest(cartIds, couponId)))
                .isInstanceOfSatisfying(BusinessException.class, ex -> {
                    assertThat(ex.getCode()).isEqualTo("COUPON_NOT_USABLE");
                    assertThat(ex.getMessage()).contains("还差");
                });

        assertThatThrownBy(() -> couponService.trial(user.getId(), trialRequest(cartIds, 999999L)))
                .isInstanceOfSatisfying(BusinessException.class,
                        ex -> assertThat(ex.getCode()).isEqualTo("NOT_FOUND"));
    }

    @Test
    void trialExcludesExpiredOrUsedCoupons() {
        User user = createUser("coupon-expired-user");
        List<Long> cartIds = prepareCart(user);
        long templateId = insertTemplate("过期券", 1, "0.00", "10.00", null, null,
                1, 100, 2, 1, nowOffset(-3600_000L), nowOffset(86400_000L), null);
        couponService.claim(user.getId(), templateId);
        jdbcTemplate.update("UPDATE user_coupon SET valid_start_time = CURRENT_TIMESTAMP - INTERVAL '2 days',"
                + " valid_end_time = CURRENT_TIMESTAMP - INTERVAL '1 day' WHERE user_id = ?", user.getId());

        CouponTrialView trial = couponService.trial(user.getId(), trialRequest(cartIds, null));
        assertThat(trial.getCoupons()).isEmpty();
        assertThat(trial.getBestCouponId()).isNull();
        assertThat(trial.getSelectedCouponId()).isNull();
        assertThat(trial.getDiscountAmount()).isEqualByComparingTo("0.00");
        assertThat(trial.getPayableAmount()).isEqualByComparingTo("150.00");
    }

    private void seedSkuProducts() {
        jdbcTemplate.update("INSERT INTO product (id, name, description, price, stock, image,"
                        + " category_id, status, has_sku, create_time, update_time)"
                        + " VALUES (?, ?, ?, ?, ?, ?, ?, 1, TRUE, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)",
                PRODUCT_A, "优惠券测试商品 A", "SKU 商品", new BigDecimal("120.00"), 0, "/a.png", 5);
        jdbcTemplate.update("INSERT INTO product (id, name, description, price, stock, image,"
                        + " category_id, status, has_sku, create_time, update_time)"
                        + " VALUES (?, ?, ?, ?, ?, ?, ?, 1, TRUE, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)",
                PRODUCT_B, "优惠券测试商品 B", "SKU 商品", new BigDecimal("30.00"), 0, "/b.png", 200);
        skuA = insertSku(PRODUCT_A, "SKU-1000-A", new BigDecimal("120.00"), 10);
        skuB = insertSku(PRODUCT_B, "SKU-1001-B", new BigDecimal("30.00"), 10);
    }

    private Long insertSku(Long productId, String skuCode, BigDecimal price, int stock) {
        return jdbcTemplate.queryForObject("INSERT INTO product_sku"
                        + " (product_id, sku_code, spec_text, price, stock, image, status,"
                        + " create_time, update_time) VALUES (?, ?, '', ?, ?, NULL, 1,"
                        + " CURRENT_TIMESTAMP, CURRENT_TIMESTAMP) RETURNING id",
                Long.class, productId, skuCode, price, stock);
    }

    private long insertTemplate(String name, int couponType, String thresholdAmount,
                                String discountAmount, String discountRate, String maxDiscountAmount,
                                int scopeType, int totalQuantity, int perUserLimit, int validityType,
                                Timestamp validStart, Timestamp validEnd, Integer validDays) {
        return jdbcTemplate.queryForObject("INSERT INTO coupon_template (name, coupon_type,"
                        + " threshold_amount, discount_amount, discount_rate, max_discount_amount,"
                        + " scope_type, total_quantity, issued_quantity, used_quantity, per_user_limit,"
                        + " receive_start_time, receive_end_time, validity_type, valid_start_time,"
                        + " valid_end_time, valid_days, status, description, create_time, update_time)"
                        + " VALUES (?, ?, CAST(? AS NUMERIC), CAST(? AS NUMERIC), CAST(? AS NUMERIC),"
                        + " CAST(? AS NUMERIC), ?, ?, 0, 0, ?, CURRENT_TIMESTAMP - INTERVAL '1 hour',"
                        + " CURRENT_TIMESTAMP + INTERVAL '1 day', ?, ?, ?, ?, 1, ?,"
                        + " CURRENT_TIMESTAMP, CURRENT_TIMESTAMP) RETURNING id",
                Long.class, name, couponType, thresholdAmount, discountAmount, discountRate,
                maxDiscountAmount, scopeType, totalQuantity, perUserLimit, validityType,
                validStart, validEnd, validDays, name);
    }

    private void insertScope(long templateId, int scopeType, Long targetId) {
        jdbcTemplate.update("INSERT INTO coupon_scope (template_id, scope_type, target_id, create_time)"
                + " VALUES (?, ?, ?, CURRENT_TIMESTAMP)", templateId, scopeType, targetId);
    }

    private List<Long> prepareCart(User user) {
        cartService.addToCart(user.getId(), PRODUCT_A, skuA, 1);
        cartService.addToCart(user.getId(), PRODUCT_B, skuB, 1);
        return jdbcTemplate.queryForList(
                "SELECT id FROM cart WHERE user_id = ? ORDER BY id", Long.class, user.getId());
    }

    private CouponTrialRequest trialRequest(List<Long> cartIds, Long userCouponId) {
        CouponTrialRequest request = new CouponTrialRequest();
        request.setCartIds(cartIds);
        request.setUserCouponId(userCouponId);
        return request;
    }

    private CouponOptionView findOption(CouponTrialView trial, Long userCouponId) {
        return trial.getCoupons().stream()
                .filter(option -> userCouponId.equals(option.getUserCouponId()))
                .findFirst().orElseThrow(AssertionError::new);
    }

    private User createUser(String username) {
        User user = new User();
        user.setUsername(username);
        user.setPassword("Secret123");
        user.setEmail(username + "@example.com");
        user.setPhone("13800000000");
        user.setAddress("Test");
        userService.register(user);
        return userMapper.findByUsername(username);
    }

    private int issuedQuantity(long templateId) {
        Integer value = jdbcTemplate.queryForObject(
                "SELECT issued_quantity FROM coupon_template WHERE id = ?", Integer.class, templateId);
        return value == null ? -1 : value;
    }

    private int count(String sql) {
        Integer value = jdbcTemplate.queryForObject(sql, Integer.class);
        return value == null ? 0 : value;
    }

    private Timestamp nowOffset(long millis) {
        return new Timestamp(System.currentTimeMillis() + millis);
    }
}
