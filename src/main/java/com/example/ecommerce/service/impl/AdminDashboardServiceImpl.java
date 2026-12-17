package com.example.ecommerce.service.impl;

import com.example.ecommerce.dto.AdminDashboardView;
import com.example.ecommerce.dto.DashboardLowStockProduct;
import com.example.ecommerce.entity.Product;
import com.example.ecommerce.mapper.AfterSaleTicketMapper;
import com.example.ecommerce.mapper.OrderMapper;
import com.example.ecommerce.mapper.PaymentMapper;
import com.example.ecommerce.mapper.ProductMapper;
import com.example.ecommerce.mapper.ProductReviewMapper;
import com.example.ecommerce.mapper.RefundMapper;
import com.example.ecommerce.mapper.UserMapper;
import com.example.ecommerce.service.AdminDashboardService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;

/** 管理端经营概览聚合实现：所有指标均从各业务表实时统计 */
@Service
public class AdminDashboardServiceImpl implements AdminDashboardService {
    /** 低库存预警阈值：在售商品库存不高于该值即计入待办 */
    private static final int LOW_STOCK_THRESHOLD = 10;
    private static final int LOW_STOCK_LIMIT = 5;
    private static final int RECENT_ORDER_LIMIT = 5;

    private final UserMapper userMapper;
    private final ProductMapper productMapper;
    private final OrderMapper orderMapper;
    private final RefundMapper refundMapper;
    private final AfterSaleTicketMapper afterSaleTicketMapper;
    private final PaymentMapper paymentMapper;
    private final ProductReviewMapper productReviewMapper;

    public AdminDashboardServiceImpl(UserMapper userMapper,
                                     ProductMapper productMapper,
                                     OrderMapper orderMapper,
                                     RefundMapper refundMapper,
                                     AfterSaleTicketMapper afterSaleTicketMapper,
                                     PaymentMapper paymentMapper,
                                     ProductReviewMapper productReviewMapper) {
        this.userMapper = userMapper;
        this.productMapper = productMapper;
        this.orderMapper = orderMapper;
        this.refundMapper = refundMapper;
        this.afterSaleTicketMapper = afterSaleTicketMapper;
        this.paymentMapper = paymentMapper;
        this.productReviewMapper = productReviewMapper;
    }

    @Override
    @Transactional(readOnly = true)
    public AdminDashboardView getOverview() {
        AdminDashboardView view = new AdminDashboardView();
        view.setUserTotal(userMapper.countAll());

        long productTotal = productMapper.countPage(null, null, null, null, null);
        long productOnSale = productMapper.countPage(null, null, 1, null, null);
        view.setProductTotal(productTotal);
        view.setProductOnSale(productOnSale);
        view.setProductOffSale(productTotal - productOnSale);
        view.setLowStockThreshold(LOW_STOCK_THRESHOLD);
        view.setLowStockCount(productMapper.countLowStock(LOW_STOCK_THRESHOLD));
        view.setLowStockProducts(toLowStockViews(
                productMapper.findLowStock(LOW_STOCK_THRESHOLD, LOW_STOCK_LIMIT)));

        view.setOrderTotal(orderMapper.countAll(null, null));
        view.setOrderPendingPayment(orderMapper.countAll(0, null));
        view.setOrderPendingShip(orderMapper.countAll(1, null));
        view.setOrderShipped(orderMapper.countAll(2, null));
        view.setOrderCompleted(orderMapper.countAll(3, null));
        view.setOrderCancelled(orderMapper.countAll(4, null));
        view.setOrderRefunded(orderMapper.countAll(5, null));
        view.setRecentOrders(orderMapper.findRecentForDashboard(RECENT_ORDER_LIMIT));

        view.setRefundPendingAudit(refundMapper.countByStatus(0));
        view.setRefundProcessing(refundMapper.countByStatus(1));
        view.setRefundWaitingReceive(refundMapper.countByStatus(7));
        view.setTicketPending(afterSaleTicketMapper.countForAdmin(0, null, null));
        view.setPaymentAbnormalPending(paymentMapper.countPendingReview());

        view.setReviewTotal(productReviewMapper.countAdmin(null, null, null));
        view.setReviewHidden(productReviewMapper.countAdmin(null, 0, null));
        view.setReviewUnreplied(productReviewMapper.countUnrepliedVisible());
        return view;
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
