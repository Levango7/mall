package com.example.ecommerce;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;

import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** 前端页面冒烟测试：确认关键页面与前后端契约标记未被破坏 */
@SpringBootTest
@AutoConfigureMockMvc
class FrontendSmokeIntegrationTest {
    @Autowired private MockMvc mockMvc;

    @Test
    void productDetailPageAndSkuEntryAreServed() throws Exception {
        String detail = getUtf8("/product-detail.html");
        assertThat(detail).contains("商品详情", "spec-option", "/skus", "skuId");

        String index = getUtf8("/index.html");
        assertThat(index).contains("product-detail.html", "选择规格");
    }

    @Test
    void checkoutPageContainsCouponSelectionContract() throws Exception {
        String checkout = getUtf8("/checkout.html");
        assertThat(checkout).contains("couponSelect", "/coupon/trial", "userCouponId", "优惠抵扣");
    }

    @Test
    void hiddenElementsStayHiddenAndCartHasCompactMobileActions() throws Exception {
        String css = getUtf8("/common.css");
        assertThat(css).contains("[hidden]", "display: none !important",
                ".cart-row .cart-actions-col", ".cart-row .cart-quantity-col",
                ".cart-row .cart-subtotal-col", ".cart-row .cart-delete-col");

        String cart = getUtf8("/cart.html");
        assertThat(cart).contains("cart-actions-col", "cart-actions", "cart-quantity-col",
                "cart-subtotal-col", "cart-delete-col",
                "removeInvalidBtn", "batchDeleteBtn", "clearCartBtn",
                "/cart/invalid", "/cart/batch", "/cart/clear", "/cart/update/sku",
                "切换规格", "skuSpec", "chooseSku");
    }

    @Test
    void loginSupportsSafeRedirectBackAndOrderDeadlinesComeFromOrderPayload() throws Exception {
        String common = getUtf8("/common.js");
        assertThat(common).contains("?redirect=", "currentRelativeUrl", "loginUrl: loginUrl");
        String login = getUtf8("/login.html");
        assertThat(login).contains("safeRedirectTarget", "index.html", "redirect");
        String order = getUtf8("/order.html");
        assertThat(order).contains("order.refundDeadline")
                .doesNotContain("'/refund/order/'");
    }

    @Test
    void orderPageContainsPaginationAddressRebuyAndShippingContract() throws Exception {
        String order = getUtf8("/order.html");
        assertThat(order).contains("/order/page", "order-countdown", "修改收货信息",
                "再次购买", "shippingCompany", "shippingNo");
    }

    @Test
    void couponCenterAndAdminCouponPagesAreServed() throws Exception {
        assertThat(getUtf8("/coupon-center.html")).contains("领券中心", "/coupon/available",
                "scopeNames", "指定商品", "指定类目",
                "id=\"mineTab\"", "我的优惠券", "/coupon/list", "id=\"mineStatusFilter\"",
                "mineStatusFilter", "已锁定", "已过期", "去使用", "查看订单 #",
                "createMineCard", "loadMine");
        assertThat(getUtf8("/admin-coupon.html")).contains("优惠券管理", "/admin/coupon/templates",
                "id=\"scopeType\"", "id=\"scopeTargetList\"", "id=\"scopeKeyword\"",
                "/product/admin/page", "/category/admin/list", "targetIds", "scopeSummary");
        assertThat(getUtf8("/checkout.html")).contains("couponScopeLabel", "scopeNames",
                "适用范围：", "已按所选优惠券试算");
        assertThat(getUtf8("/common.js")).contains("coupon-center.html", "admin-coupon.html");
        assertThat(getUtf8("/common.css")).contains(".scope-target-list", ".scope-target-item",
                ".coupon-card.is-inactive .coupon-card-header");
    }

    @Test
    void adminDashboardPageAndNavEntryAreServed() throws Exception {
        String page = getUtf8("/admin-dashboard.html");
        assertThat(page).contains("经营概览", "requireUser('admin-dashboard')",
                "只有管理员可以访问经营概览", "/admin/dashboard", "id=\"refreshButton\"",
                "createTodoCard", "createStatCard", "createLowStockCard", "createRecentOrdersCard",
                "待发货订单", "待审批退款", "待商家收货", "待处理工单", "异常支付单", "待回复评价",
                "低库存商品", "最近订单", "订单状态分布", "dashboard-todo", "dashboard-table",
                "dashboard-order-no");
        assertThat(getUtf8("/common.js")).contains("admin-dashboard.html", "工作台");
    }

    @Test
    void adminReviewPageAndNavEntryAreServed() throws Exception {
        String page = getUtf8("/admin-review.html");
        assertThat(page).contains("评价管理", "requireUser('admin-review')",
                "只有管理员可以访问评价管理", "id=\"statusFilter\"", "id=\"keywordFilter\"",
                "id=\"reviewPager\"", "/admin/review/page", "/admin/review/",
                "createReviewRow", "评分", "评价内容", "匿名展示", "隐藏", "恢复展示",
                "不再计入商品评分与公开列表", "review-content", "review-table",
                "商家回复", "openReplyDialog", "submitReply", "保存回复", "清除回复",
                "修改回复", "/reply", "replyContent", "review-reply", "review-actions");
        assertThat(getUtf8("/product-detail.html")).contains("商家回复", "replyContent",
                "replyTime", "review-reply");
        assertThat(getUtf8("/common.js")).contains("admin-review.html", "评价管理");
        assertThat(getUtf8("/common.css")).contains(".review-reply", ".review-reply-content",
                ".review-actions");
    }

    @Test
    void indexPageContainsSearchCategoryAndPaginationContract() throws Exception {
        String index = getUtf8("/index.html");
        assertThat(index).contains("/product/page", "categorySelect", "productPager", "搜索商品",
                "sortSelect", "minPriceInput", "maxPriceInput", "价格区间（元）",
                "默认排序", "最新上架", "价格从低到高", "价格从高到低",
                "price_asc", "price_desc", "最低价不能高于最高价");
    }

    @Test
    void adminProductPageContainsProductSearchAndSkuConfigContract() throws Exception {
        String adminProduct = getUtf8("/admin-product.html");
        assertThat(adminProduct).contains("商品管理", "/product/admin/page",
                "/skus/config", "生成 SKU 组合", "existingSkuBody");
        assertThat(getUtf8("/common.js")).contains("admin-product.html", "商品管理");
    }

    @Test
    void adminCategoryPageAndNavEntryAreServed() throws Exception {
        String page = getUtf8("/admin-category.html");
        assertThat(page).contains("分类管理", "requireUser('admin-category')",
                "只有管理员可以访问分类管理", "/category/admin/list", "/category/add",
                "/category/update/", "/category/delete/", "CATEGORY_NAME_EXISTS",
                "CATEGORY_IN_USE", "productCount", "window.confirm", "cancelEditBtn",
                "该分类下仍有商品，请先调整商品分类");
        assertThat(getUtf8("/common.js")).contains("admin-category.html", "分类管理",
                "navbar-expand-xxl");
        assertThat(getUtf8("/common.css")).contains("navbar-expand-xxl .navbar-nav .nav-link",
                "white-space: nowrap");
    }

    @Test
    void profilePageAndNavigationAreServed() throws Exception {
        String page = getUtf8("/profile.html");
        assertThat(page).contains("账号设置", "requireUser('profile')", "/user/profile",
                "/user/password", "currentPassword", "newPassword", "confirmPassword",
                "两次输入的新密码不一致", "passwordChanged=1", "修改密码并重新登录");
        assertThat(getUtf8("/common.js")).contains("profile.html", "账号设置", "nav-username");
        assertThat(getUtf8("/common.css")).contains(".nav-username", "text-overflow: ellipsis",
                ".admin-nav .container", "max-width: 1400px");
        assertThat(getUtf8("/login.html")).contains("get('passwordChanged')", "密码已修改，请使用新密码重新登录");
    }

    @Test
    void addressBookAndCheckoutAddressSelectionAreServed() throws Exception {
        String address = getUtf8("/address.html");
        assertThat(address).contains("地址簿", "/user/address", "设为默认", "保存地址");

        String checkout = getUtf8("/checkout.html");
        assertThat(checkout).contains("addressSelect", "/user/address", "新增地址", "saveNewAddressBtn");
        assertThat(getUtf8("/common.js")).contains("address.html", "地址簿");
    }

    @Test
    void orderPageContainsItemizedAfterSaleAndReturnLogisticsContract() throws Exception {
        String order = getUtf8("/order.html");
        assertThat(order).contains("/refund/quote", "/return-ship", "/confirm-receipt",
                "afterSaleType", "after-sale-check", "填写退货物流", "确认收货并退款",
                "refundableQuantity", "returnAddress", "refundWindowClosed",
                "已超过售后申请期限", "order.refundMode",
                "/attachments", "/audit-logs", "afterSaleEvidence",
                "validateEvidenceFiles", "uploadEvidenceFiles", "上传凭证", "售后进度",
                "凭证（可选）")
                .contains("await loadRefundDeadlines(data.items)",
                        "await loadRefundDeadlines([data])",
                        "Number(order.refundMode) === 1",
                        "申请平台介入", "platform-intervention", "平台介入中");
        assertThat(getUtf8("/common.js")).contains("assetUrl");
    }

    @Test
    void adminRefundWorkbenchPageAndNavEntryAreServed() throws Exception {
        String page = getUtf8("/admin-refund.html");
        assertThat(page).contains("售后工作台", "requireUser('admin-refund')",
                "只有管理员可以访问售后工作台", "filterForm", "refundList", "detailPanel",
                "summaryPending", "summaryWaitingReturn", "summaryWaitingReceipt", "summaryProcessing",
                "/refund/list", "PAGE_SIZE", "applyFilters", "renderSummary", "statusClass",
                "没有符合筛选条件的售后单", "/audit-logs", "/attachments", "/order/detail/",
                "renderDetail", "商品明细", "退货信息", "操作时间线",
                "createActionSection", "submitAction", "'approve'", "'reject'", "'confirm-receipt'",
                "'sync'", "/refund/' + encodeURIComponent", "同步渠道状态", "拒绝原因不能为空", "确认执行",
                "platformIntervened", "平台介入");
        assertThat(getUtf8("/common.js")).contains("admin-refund.html", "售后工作台");
    }

    @Test
    void productReviewAndFavoriteContractsAreServed() throws Exception {
        String detail = getUtf8("/product-detail.html");
        assertThat(detail).contains("商品评价", "/review/product/", "rating-stars",
                "/favorite/status/", "已收藏", "toggleFavorite");

        String order = getUtf8("/order.html");
        assertThat(order).contains("openReviewDialog", "canReviewItem", "已评价",
                "评价内容", "提交评价", "'/review'",
                "查看物流", "/logistics/", "logistics-timeline");

        String favorites = getUtf8("/favorites.html");
        assertThat(favorites).contains("我的收藏", "/favorite/page", "取消收藏", "加入购物车");
        assertThat(getUtf8("/common.js")).contains("favorites.html", "收藏夹");
    }

    @Test
    void orderPageContainsAfterSaleTicketContract() throws Exception {
        String order = getUtf8("/order.html");
        assertThat(order).contains("换货/维修", "/after-sale/tickets", "canApplyAfterSale",
                "loadAfterSaleTickets", "afterSaleTicketsByOrderId", "换货 / 维修工单",
                "申请换货 / 维修", "取消申请", "申请平台介入", "问题描述");
    }

    @Test
    void adminAfterSalePageAndNavEntryAreServed() throws Exception {
        String page = getUtf8("/admin-after-sale.html");
        assertThat(page).contains("售后工单", "requireUser('admin-after-sale')",
                "只有管理员可以访问售后工单", "filterForm", "ticketList", "detailPanel",
                "/after-sale/tickets/admin", "createTicketRow", "createActionSection",
                "'approve'", "'reject'", "'complete'", "同意", "拒绝", "标记完成",
                "拒绝时请填写处理备注", "platformIntervened", "平台介入", "处理备注",
                "ticket-info-grid", "@media (max-width: 575.98px)");
        assertThat(getUtf8("/common.js")).contains("admin-after-sale.html", "售后工单");
    }

    private String getUtf8(String path) throws Exception {
        return mockMvc.perform(get(path))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
    }
}
