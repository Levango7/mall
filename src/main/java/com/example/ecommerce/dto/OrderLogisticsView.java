package com.example.ecommerce.dto;

import java.util.Date;
import java.util.List;

/** 订单物流信息与轨迹 */
public class OrderLogisticsView {
    private Long orderId;
    private String orderNo;
    private String shippingCompany;
    private String shippingNo;
    private Date shipTime;
    private Date completeTime;
    private Integer orderStatus;
    private String currentStatus;
    private List<LogisticsTraceView> traces;

    public Long getOrderId() { return orderId; }
    public void setOrderId(Long orderId) { this.orderId = orderId; }
    public String getOrderNo() { return orderNo; }
    public void setOrderNo(String orderNo) { this.orderNo = orderNo; }
    public String getShippingCompany() { return shippingCompany; }
    public void setShippingCompany(String shippingCompany) { this.shippingCompany = shippingCompany; }
    public String getShippingNo() { return shippingNo; }
    public void setShippingNo(String shippingNo) { this.shippingNo = shippingNo; }
    public Date getShipTime() { return shipTime; }
    public void setShipTime(Date shipTime) { this.shipTime = shipTime; }
    public Date getCompleteTime() { return completeTime; }
    public void setCompleteTime(Date completeTime) { this.completeTime = completeTime; }
    public Integer getOrderStatus() { return orderStatus; }
    public void setOrderStatus(Integer orderStatus) { this.orderStatus = orderStatus; }
    public String getCurrentStatus() { return currentStatus; }
    public void setCurrentStatus(String currentStatus) { this.currentStatus = currentStatus; }
    public List<LogisticsTraceView> getTraces() { return traces; }
    public void setTraces(List<LogisticsTraceView> traces) { this.traces = traces; }
}
