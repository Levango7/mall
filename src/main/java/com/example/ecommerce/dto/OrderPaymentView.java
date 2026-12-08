package com.example.ecommerce.dto;

import com.example.ecommerce.entity.Payment;

import java.math.BigDecimal;
import java.util.Date;

/** 订单关联的支付单信息 */
public class OrderPaymentView {
    private String paymentNo;
    private String provider;
    private BigDecimal amount;
    private Integer status;
    private Date paidTime;
    private Date expireTime;

    public static OrderPaymentView from(Payment payment) {
        if (payment == null) {
            return null;
        }
        OrderPaymentView view = new OrderPaymentView();
        view.paymentNo = payment.getPaymentNo();
        view.provider = payment.getProvider();
        view.amount = payment.getAmount();
        view.status = payment.getStatus();
        view.paidTime = payment.getPaidTime();
        view.expireTime = payment.getExpireTime();
        return view;
    }

    public String getPaymentNo() { return paymentNo; }
    public String getProvider() { return provider; }
    public BigDecimal getAmount() { return amount; }
    public Integer getStatus() { return status; }
    public Date getPaidTime() { return paidTime; }
    public Date getExpireTime() { return expireTime; }
}
