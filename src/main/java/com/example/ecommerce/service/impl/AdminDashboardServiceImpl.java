package com.example.ecommerce.service.impl;

import com.example.ecommerce.dto.AdminDashboardView;
import com.example.ecommerce.dto.DashboardLowStockProduct;
import com.example.ecommerce.entity.Product;
import com.example.ecommerce.mapper.AdminDashboardMapper;
import com.example.ecommerce.mapper.OrderMapper;
import com.example.ecommerce.mapper.ProductMapper;
import com.example.ecommerce.service.AdminDashboardService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** 管理端经营概览聚合实现：所有指标均从各业务表实时统计 */
@Service
public class AdminDashboardServiceImpl implements AdminDashboardService {
    /** 低库存预警阈值：在售商品库存不高于该值即计入待办 */
    private static final int LOW_STOCK_THRESHOLD = 10;
    private static final int LOW_STOCK_LIMIT = 5;
    private static final int RECENT_ORDER_LIMIT = 5;

    private final AdminDashboardMapper dashboardMapper;
    private final ProductMapper productMapper;
    private final OrderMapper orderMapper;

    public AdminDashboardServiceImpl(AdminDashboardMapper dashboardMapper,
                                     ProductMapper productMapper,
                                     OrderMapper orderMapper) {
        this.dashboardMapper = dashboardMapper;
        this.productMapper = productMapper;
        this.orderMapper = orderMapper;
    }

    @Override
    @Transactional(readOnly = true)
    public AdminDashboardView getOverview() {
        Map<String, Object> counts = dashboardMapper.countOverview(LOW_STOCK_THRESHOLD);
        AdminDashboardView view = new AdminDashboardView();
        view.setUserTotal(longValue(counts, "userTotal"));
        long productTotal = longValue(counts, "productTotal");
        long productOnSale = longValue(counts, "productOnSale");
        view.setProductTotal(productTotal);
        view.setProductOnSale(productOnSale);
        view.setProductOffSale(productTotal - productOnSale);
        view.setLowStockThreshold(LOW_STOCK_THRESHOLD);
        view.setLowStockCount(longValue(counts, "lowStockCount"));
        view.setLowStockProducts(toLowStockViews(
                productMapper.findLowStock(LOW_STOCK_THRESHOLD, LOW_STOCK_LIMIT)));

        view.setOrderTotal(longValue(counts, "orderTotal"));
        view.setOrderPendingPayment(longValue(counts, "orderPendingPayment"));
        view.setOrderPendingShip(longValue(counts, "orderPendingShip"));
        view.setOrderShipped(longValue(counts, "orderShipped"));
        view.setOrderCompleted(longValue(counts, "orderCompleted"));
        view.setOrderCancelled(longValue(counts, "orderCancelled"));
        view.setOrderRefunded(longValue(counts, "orderRefunded"));
        view.setRecentOrders(orderMapper.findRecentForDashboard(RECENT_ORDER_LIMIT));

        view.setRefundPendingAudit(longValue(counts, "refundPendingAudit"));
        view.setRefundProcessing(longValue(counts, "refundProcessing"));
        view.setRefundWaitingReceive(longValue(counts, "refundWaitingReceive"));
        view.setTicketPending(longValue(counts, "ticketPending"));
        view.setPaymentAbnormalPending(longValue(counts, "paymentAbnormalPending"));

        view.setReviewTotal(longValue(counts, "reviewTotal"));
        view.setReviewHidden(longValue(counts, "reviewHidden"));
        view.setReviewUnreplied(longValue(counts, "reviewUnreplied"));
        return view;
    }

    private long longValue(Map<String, Object> counts, String key) {
        Object value = counts == null ? null : counts.get(key);
        return value instanceof Number number ? number.longValue() : 0L;
    }

    private List<DashboardLowStockProduct> toLowStockViews(List<Product> products) {
        List<DashboardLowStockProduct> views = new ArrayList<>();
        if (products == null) {
            return views;
        }
        for (Product product : products) {
            DashboardLowStockProduct item = new DashboardLowStockProduct();
            item.setId(product.getId());
            item.setName(product.getName());
            item.setPrice(product.getPrice());
            item.setStock(product.getStock());
            views.add(item);
        }
        return views;
    }
}
