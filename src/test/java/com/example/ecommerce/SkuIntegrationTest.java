package com.example.ecommerce;

import com.example.ecommerce.common.BusinessException;
import com.example.ecommerce.dto.CartItemView;
import com.example.ecommerce.dto.CreateOrderRequest;
import com.example.ecommerce.dto.OrderCreateView;
import com.example.ecommerce.dto.OrderDetailView;
import com.example.ecommerce.dto.OrderItemView;
import com.example.ecommerce.dto.ProductSkuView;
import com.example.ecommerce.dto.SkuView;
import com.example.ecommerce.entity.User;
import com.example.ecommerce.mapper.UserMapper;
import com.example.ecommerce.service.CartService;
import com.example.ecommerce.service.OrderService;
import com.example.ecommerce.service.OrderTimeoutService;
import com.example.ecommerce.service.ProductSkuService;
import com.example.ecommerce.service.UserService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import java.math.BigDecimal;
import java.util.Collections;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
class SkuIntegrationTest {
    private static final long MULTI_PRODUCT_ID = 1000L;

    @Autowired private ProductSkuService productSkuService;
    @Autowired private CartService cartService;
    @Autowired private OrderService orderService;
    @Autowired private OrderTimeoutService orderTimeoutService;
    @Autowired private UserService userService;
    @Autowired private UserMapper userMapper;
    @Autowired private JdbcTemplate jdbcTemplate;

    private Long skuBlack128;
    private Long skuWhite256;
    private Long skuWhite128;

    @BeforeEach
    void setUp() {
        jdbcTemplate.execute("TRUNCATE TABLE coupon_event_log, user_coupon, coupon_scope, coupon_template,"
                + " product_sku_spec, product_sku, product_spec_value, product_spec,"
                + " payment_notify_log, payment, refund, order_item, \"order\", cart, \"user\""
                + " RESTART IDENTITY CASCADE");
        jdbcTemplate.update("DELETE FROM product WHERE id = ?", MULTI_PRODUCT_ID);
        jdbcTemplate.update("UPDATE product SET stock = 100, status = 1, has_sku = FALSE WHERE id IN (1, 2, 3)");
        seedMultiSkuProduct();
    }

    /** 清理本次测试创建的多规格商品，避免影响依赖 product 清理的其他用例 */
    @AfterEach
    void tearDown() {
        jdbcTemplate.execute("TRUNCATE TABLE product_sku_spec, product_sku, product_spec_value, product_spec"
                + " RESTART IDENTITY CASCADE");
        jdbcTemplate.update("DELETE FROM product WHERE id = ?", MULTI_PRODUCT_ID);
    }

    @Test
    void skuQueryReturnsSpecsAndSkus() {
        ProductSkuView view = productSkuService.getProductSkus(MULTI_PRODUCT_ID);
        assertThat(view.isHasSku()).isTrue();
        assertThat(view.getSpecs()).hasSize(2);
        assertThat(view.getSpecs().get(0).getName()).isEqualTo("颜色");
        assertThat(view.getSpecs().get(0).getValues()).extracting("value")
                .containsExactly("黑色", "白色");
        assertThat(view.getSpecs().get(1).getName()).isEqualTo("存储");
        assertThat(view.getSkus()).hasSize(3);

        SkuView black = view.getSkus().get(0);
        assertThat(black.getId()).isEqualTo(skuBlack128);
        assertThat(black.getSkuCode()).isEqualTo("SKU-1000-BLACK-128");
        assertThat(black.getSpecText()).isEqualTo("黑色 / 128GB");
        assertThat(black.getPrice()).isEqualByComparingTo("2999.00");
        assertThat(black.getStock()).isEqualTo(5);
        assertThat(black.getSpecValueIds()).hasSize(2);
        assertThat(view.getSkus()).extracting(SkuView::getStatus).containsExactly(1, 1, 0);

        ProductSkuView legacy = productSkuService.getProductSkus(1L);
        assertThat(legacy.isHasSku()).isFalse();
        assertThat(legacy.getSpecs()).isEmpty();
        assertThat(legacy.getSkus()).isEmpty();
    }

    @Test
    void cartSupportsSkuAndRejectsInvalidSku() {
        User user = createUser("sku-cart-user");
        cartService.addToCart(user.getId(), MULTI_PRODUCT_ID, skuBlack128, 2);
        cartService.addToCart(user.getId(), MULTI_PRODUCT_ID, skuBlack128, 1);
        cartService.addToCart(user.getId(), MULTI_PRODUCT_ID, skuWhite256, 1);

        List<CartItemView> items = cartService.findByUserId(user.getId());
        assertThat(items).hasSize(2);
        CartItemView black = items.stream()
                .filter(item -> skuBlack128.equals(item.getSkuId()))
                .findFirst().orElseThrow(AssertionError::new);
        assertThat(black.getSkuId()).isEqualTo(skuBlack128);
        assertThat(black.getQuantity()).isEqualTo(3);
        assertThat(black.getSkuSpec()).isEqualTo("黑色 / 128GB");
        assertThat(black.getSkuCode()).isEqualTo("SKU-1000-BLACK-128");
        assertThat(black.getPrice()).isEqualByComparingTo("2999.00");
        assertThat(black.getSubtotal()).isEqualByComparingTo("8997.00");
        assertThat(black.isAvailable()).isTrue();

        assertThatThrownBy(() -> cartService.addToCart(user.getId(), MULTI_PRODUCT_ID, null, 1))
                .isInstanceOfSatisfying(BusinessException.class,
                        ex -> assertThat(ex.getCode()).isEqualTo("INVALID_ARGUMENT"));
        assertThatThrownBy(() -> cartService.addToCart(user.getId(), MULTI_PRODUCT_ID, skuWhite128, 1))
                .isInstanceOfSatisfying(BusinessException.class,
                        ex -> assertThat(ex.getCode()).isEqualTo("SKU_UNAVAILABLE"));
        assertThatThrownBy(() -> cartService.addToCart(user.getId(), 1L, skuBlack128, 1))
                .isInstanceOfSatisfying(BusinessException.class,
                        ex -> assertThat(ex.getCode()).isEqualTo("INVALID_ARGUMENT"));
        assertThatThrownBy(() -> cartService.addToCart(user.getId(), MULTI_PRODUCT_ID, 999999L, 1))
                .isInstanceOfSatisfying(BusinessException.class,
                        ex -> assertThat(ex.getCode()).isEqualTo("NOT_FOUND"));
        // 白色 256GB 已有 1 件，库存 2 件，再加 2 件会超出库存
        assertThatThrownBy(() -> cartService.addToCart(user.getId(), MULTI_PRODUCT_ID, skuWhite256, 2))
                .isInstanceOfSatisfying(BusinessException.class,
                        ex -> assertThat(ex.getCode()).isEqualTo("INSUFFICIENT_STOCK"));
    }

    @Test
    void orderUsesSkuPriceStockAndSnapshot() {
        User user = createUser("sku-order-user");
        cartService.addToCart(user.getId(), MULTI_PRODUCT_ID, skuBlack128, 2);
        Long cartId = jdbcTemplate.queryForObject(
                "SELECT id FROM cart WHERE user_id = ?", Long.class, user.getId());

        OrderCreateView created = orderService.createFromCart(user.getId(),
                orderRequest(Collections.singletonList(cartId), "sku-order-key-0001"));
        OrderDetailView detail = orderService.getForUser(user.getId(), created.getOrderId(), false);

        assertThat(detail.getGoodsAmount()).isEqualByComparingTo("5998.00");
        assertThat(detail.getDiscountAmount()).isEqualByComparingTo("0.00");
        assertThat(detail.getTotalAmount()).isEqualByComparingTo("5998.00");
        assertThat(detail.getItems()).hasSize(1);
        OrderItemView item = detail.getItems().get(0);
        assertThat(item.getSkuId()).isEqualTo(skuBlack128);
        assertThat(item.getSkuCode()).isEqualTo("SKU-1000-BLACK-128");
        assertThat(item.getSkuName()).isEqualTo("测试手机 黑色 / 128GB");
        assertThat(item.getSkuImage()).isEqualTo("/sku-black.png");
        assertThat(item.getPrice()).isEqualByComparingTo("2999.00");
        assertThat(item.getSkuSpec()).contains("黑色").contains("128GB");
        assertThat(jdbcTemplate.queryForObject(
                "SELECT sku_spec ->> '颜色' FROM order_item WHERE order_id = ?",
                String.class, created.getOrderId())).isEqualTo("黑色");
        assertThat(skuStock(skuBlack128)).isEqualTo(3);
        assertThat(productStock(MULTI_PRODUCT_ID)).isZero();
        assertThat(count("SELECT COUNT(*) FROM cart")).isZero();
    }

    @Test
    void cancelOrderRestoresSkuStock() {
        User user = createUser("sku-cancel-user");
        cartService.addToCart(user.getId(), MULTI_PRODUCT_ID, skuWhite256, 1);
        Long cartId = jdbcTemplate.queryForObject(
                "SELECT id FROM cart WHERE user_id = ?", Long.class, user.getId());
        OrderCreateView created = orderService.createFromCart(user.getId(),
                orderRequest(Collections.singletonList(cartId), "sku-cancel-key-0001"));
        assertThat(skuStock(skuWhite256)).isEqualTo(1);

        orderService.changeStatus(user.getId(), false, created.getOrderId(), "CANCEL");

        assertThat(skuStock(skuWhite256)).isEqualTo(2);
        assertThat(jdbcTemplate.queryForObject(
                "SELECT status FROM \"order\" WHERE id = ?", Integer.class, created.getOrderId()))
                .isEqualTo(4);
    }

    @Test
    void timeoutCloseRestoresSkuStock() {
        User user = createUser("sku-timeout-user");
        cartService.addToCart(user.getId(), MULTI_PRODUCT_ID, skuBlack128, 2);
        Long cartId = jdbcTemplate.queryForObject(
                "SELECT id FROM cart WHERE user_id = ?", Long.class, user.getId());
        OrderCreateView created = orderService.createFromCart(user.getId(),
                orderRequest(Collections.singletonList(cartId), "sku-timeout-key-0001"));
        assertThat(skuStock(skuBlack128)).isEqualTo(3);

        jdbcTemplate.update("UPDATE \"order\" SET create_time = CURRENT_TIMESTAMP - INTERVAL '2 hours'"
                + " WHERE id = ?", created.getOrderId());

        assertThat(orderTimeoutService.closeIfExpired(created.getOrderId())).isTrue();
        assertThat(skuStock(skuBlack128)).isEqualTo(5);
        assertThat(jdbcTemplate.queryForObject(
                "SELECT status FROM \"order\" WHERE id = ?", Integer.class, created.getOrderId()))
                .isEqualTo(4);
    }

    @Test
    void switchSkuUpdatesOrMergesCartItem() {
        User user = createUser("sku-switch-user");
        cartService.addToCart(user.getId(), MULTI_PRODUCT_ID, skuBlack128, 2);
        cartService.addToCart(user.getId(), MULTI_PRODUCT_ID, skuWhite256, 1);
        Long whiteCartId = jdbcTemplate.queryForObject(
                "SELECT id FROM cart WHERE user_id = ? AND sku_id = ?", Long.class,
                user.getId(), skuWhite256);

        // 白色 256GB 切换到黑色 128GB：黑色已在购物车中，合并数量
        cartService.switchSku(user.getId(), whiteCartId, skuBlack128);
        List<CartItemView> items = cartService.findByUserId(user.getId());
        assertThat(items).hasSize(1);
        CartItemView merged = items.get(0);
        assertThat(merged.getSkuId()).isEqualTo(skuBlack128);
        assertThat(merged.getQuantity()).isEqualTo(3);
        assertThat(merged.getSubtotal()).isEqualByComparingTo("8997.00");

        // 切换到库存不足的规格（白色 256GB 库存 2，合并后数量 3）
        assertThatThrownBy(() -> cartService.switchSku(user.getId(), merged.getId(), skuWhite256))
                .isInstanceOfSatisfying(BusinessException.class,
                        ex -> assertThat(ex.getCode()).isEqualTo("INSUFFICIENT_STOCK"));
        // 切换到下架规格
        assertThatThrownBy(() -> cartService.switchSku(user.getId(), merged.getId(), skuWhite128))
                .isInstanceOfSatisfying(BusinessException.class,
                        ex -> assertThat(ex.getCode()).isEqualTo("SKU_UNAVAILABLE"));
        // 切换到不存在的规格
        assertThatThrownBy(() -> cartService.switchSku(user.getId(), merged.getId(), 999999L))
                .isInstanceOfSatisfying(BusinessException.class,
                        ex -> assertThat(ex.getCode()).isEqualTo("NOT_FOUND"));
        // 切换到相同规格为幂等操作
        cartService.switchSku(user.getId(), merged.getId(), skuBlack128);

        // 单规格商品不支持规格切换
        cartService.addToCart(user.getId(), 1L, 1);
        Long legacyCartId = jdbcTemplate.queryForObject(
                "SELECT id FROM cart WHERE user_id = ? AND sku_id IS NULL", Long.class, user.getId());
        assertThatThrownBy(() -> cartService.switchSku(user.getId(), legacyCartId, skuBlack128))
                .isInstanceOfSatisfying(BusinessException.class,
                        ex -> assertThat(ex.getCode()).isEqualTo("INVALID_ARGUMENT"));
    }

    private void seedMultiSkuProduct() {
        jdbcTemplate.update("INSERT INTO product (id, name, description, price, stock, image,"
                        + " category_id, status, has_sku, create_time, update_time)"
                        + " VALUES (?, ?, ?, ?, ?, ?, ?, 1, TRUE, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)",
                MULTI_PRODUCT_ID, "测试手机", "多规格测试商品", new BigDecimal("99.00"), 0,
                "/p1000.png", 5);
        Long colorSpecId = insertSpec(MULTI_PRODUCT_ID, "颜色", 0);
        Long storageSpecId = insertSpec(MULTI_PRODUCT_ID, "存储", 1);
        Long blackId = insertSpecValue(colorSpecId, "黑色", "/black.png", 0);
        Long whiteId = insertSpecValue(colorSpecId, "白色", null, 1);
        Long gb128Id = insertSpecValue(storageSpecId, "128GB", null, 0);
        Long gb256Id = insertSpecValue(storageSpecId, "256GB", null, 1);
        skuBlack128 = insertSku("SKU-1000-BLACK-128", "黑色 / 128GB",
                new BigDecimal("2999.00"), 5, "/sku-black.png", 1);
        skuWhite256 = insertSku("SKU-1000-WHITE-256", "白色 / 256GB",
                new BigDecimal("3999.00"), 2, null, 1);
        skuWhite128 = insertSku("SKU-1000-WHITE-128", "白色 / 128GB",
                new BigDecimal("3199.00"), 0, null, 0);
        insertSkuSpec(skuBlack128, colorSpecId, blackId);
        insertSkuSpec(skuBlack128, storageSpecId, gb128Id);
        insertSkuSpec(skuWhite256, colorSpecId, whiteId);
        insertSkuSpec(skuWhite256, storageSpecId, gb256Id);
        insertSkuSpec(skuWhite128, colorSpecId, whiteId);
        insertSkuSpec(skuWhite128, storageSpecId, gb128Id);
    }

    private Long insertSpec(Long productId, String name, int sortNo) {
        return jdbcTemplate.queryForObject("INSERT INTO product_spec"
                        + " (product_id, name, sort_no, create_time, update_time)"
                        + " VALUES (?, ?, ?, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP) RETURNING id",
                Long.class, productId, name, sortNo);
    }

    private Long insertSpecValue(Long specId, String value, String image, int sortNo) {
        return jdbcTemplate.queryForObject("INSERT INTO product_spec_value"
                        + " (spec_id, value, image, sort_no, create_time)"
                        + " VALUES (?, ?, ?, ?, CURRENT_TIMESTAMP) RETURNING id",
                Long.class, specId, value, image, sortNo);
    }

    private Long insertSku(String skuCode, String specText, BigDecimal price, int stock,
                           String image, int status) {
        return jdbcTemplate.queryForObject("INSERT INTO product_sku"
                        + " (product_id, sku_code, spec_text, price, stock, image, status,"
                        + " create_time, update_time) VALUES (?, ?, ?, ?, ?, ?, ?,"
                        + " CURRENT_TIMESTAMP, CURRENT_TIMESTAMP) RETURNING id",
                Long.class, MULTI_PRODUCT_ID, skuCode, specText, price, stock, image, status);
    }

    private void insertSkuSpec(Long skuId, Long specId, Long specValueId) {
        jdbcTemplate.update("INSERT INTO product_sku_spec (sku_id, spec_id, spec_value_id)"
                + " VALUES (?, ?, ?)", skuId, specId, specValueId);
    }

    private CreateOrderRequest orderRequest(List<Long> cartIds, String key) {
        CreateOrderRequest request = new CreateOrderRequest();
        request.setCartIds(cartIds);
        request.setRecipientName("Test User");
        request.setRecipientPhone("13800000000");
        request.setRecipientAddress("Test Address");
        request.setIdempotencyKey(key);
        return request;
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

    private int skuStock(Long skuId) {
        Integer stock = jdbcTemplate.queryForObject(
                "SELECT stock FROM product_sku WHERE id = ?", Integer.class, skuId);
        return stock == null ? -1 : stock;
    }

    private int productStock(Long productId) {
        Integer stock = jdbcTemplate.queryForObject(
                "SELECT stock FROM product WHERE id = ?", Integer.class, productId);
        return stock == null ? -1 : stock;
    }

    private int count(String sql) {
        Integer value = jdbcTemplate.queryForObject(sql, Integer.class);
        return value == null ? 0 : value;
    }
}
