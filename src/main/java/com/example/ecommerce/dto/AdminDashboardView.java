package com.example.ecommerce.dto;

import java.util.ArrayList;
import java.util.List;

/** 管理端经营概览：商品、订单、售后、支付与评价运营汇总 */
public class AdminDashboardView {
    private long userTotal;

    private long productTotal;
    private long productOnSale;
    private long productOffSale;
    private int lowStockThreshold;
    private long lowStockCount;
    private List<DashboardLowStockProduct> lowStockProducts = new ArrayList<>();

    private long orderTotal;
    private long orderPendingPayment;
    private long orderPendingShip;
    private long orderShipped;
    private long orderCompleted;
    private long orderCancelled;
    private long orderRefunded;
    private List<DashboardOrderView> recentOrders = new ArrayList<>();

    private long refundPendingAudit;
    private long refundProcessing;
    private long refundWaitingReceive;
    private long ticketPending;
    private long paymentAbnormalPending;

    private long reviewTotal;
    private long reviewHidden;
    private long reviewUnreplied;

    public long getUserTotal() { return userTotal; }
    public void setUserTotal(long userTotal) { this.userTotal = userTotal; }

    public long getProductTotal() { return productTotal; }
    public void setProductTotal(long productTotal) { this.productTotal = productTotal; }
    public long getProductOnSale() { return productOnSale; }
    public void setProductOnSale(long productOnSale) { this.productOnSale = productOnSale; }
    public long getProductOffSale() { return productOffSale; }
    public void setProductOffSale(long productOffSale) { this.productOffSale = productOffSale; }
    public int getLowStockThreshold() { return lowStockThreshold; }
    public void setLowStockThreshold(int lowStockThreshold) { this.lowStockThreshold = lowStockThreshold; }
    public long getLowStockCount() { return lowStockCount; }
    public void setLowStockCount(long lowStockCount) { this.lowStockCount = lowStockCount; }
    public List<DashboardLowStockProduct> getLowStockProducts() { return lowStockProducts; }
    public void setLowStockProducts(List<DashboardLowStockProduct> lowStockProducts) {
        this.lowStockProducts = lowStockProducts == null ? new ArrayList<>() : lowStockProducts;
    }

    public long getOrderTotal() { return orderTotal; }
    public void setOrderTotal(long orderTotal) { this.orderTotal = orderTotal; }
    public long getOrderPendingPayment() { return orderPendingPayment; }
    public void setOrderPendingPayment(long orderPendingPayment) { this.orderPendingPayment = orderPendingPayment; }
    public long getOrderPendingShip() { return orderPendingShip; }
    public void setOrderPendingShip(long orderPendingShip) { this.orderPendingShip = orderPendingShip; }
    public long getOrderShipped() { return orderShipped; }
    public void setOrderShipped(long orderShipped) { this.orderShipped = orderShipped; }
    public long getOrderCompleted() { return orderCompleted; }
    public void setOrderCompleted(long orderCompleted) { this.orderCompleted = orderCompleted; }
    public long getOrderCancelled() { return orderCancelled; }
    public void setOrderCancelled(long orderCancelled) { this.orderCancelled = orderCancelled; }
    public long getOrderRefunded() { return orderRefunded; }
    public void setOrderRefunded(long orderRefunded) { this.orderRefunded = orderRefunded; }
    public List<DashboardOrderView> getRecentOrders() { return recentOrders; }
    public void setRecentOrders(List<DashboardOrderView> recentOrders) {
        this.recentOrders = recentOrders == null ? new ArrayList<>() : recentOrders;
    }

    public long getRefundPendingAudit() { return refundPendingAudit; }
    public void setRefundPendingAudit(long refundPendingAudit) { this.refundPendingAudit = refundPendingAudit; }
    public long getRefundProcessing() { return refundProcessing; }
    public void setRefundProcessing(long refundProcessing) { this.refundProcessing = refundProcessing; }
    public long getRefundWaitingReceive() { return refundWaitingReceive; }
    public void setRefundWaitingReceive(long refundWaitingReceive) { this.refundWaitingReceive = refundWaitingReceive; }
    public long getTicketPending() { return ticketPending; }
    public void setTicketPending(long ticketPending) { this.ticketPending = ticketPending; }
    public long getPaymentAbnormalPending() { return paymentAbnormalPending; }
    public void setPaymentAbnormalPending(long paymentAbnormalPending) {
        this.paymentAbnormalPending = paymentAbnormalPending;
    }

    public long getReviewTotal() { return reviewTotal; }
    public void setReviewTotal(long reviewTotal) { this.reviewTotal = reviewTotal; }
    public long getReviewHidden() { return reviewHidden; }
    public void setReviewHidden(long reviewHidden) { this.reviewHidden = reviewHidden; }
    public long getReviewUnreplied() { return reviewUnreplied; }
    public void setReviewUnreplied(long reviewUnreplied) { this.reviewUnreplied = reviewUnreplied; }
}
