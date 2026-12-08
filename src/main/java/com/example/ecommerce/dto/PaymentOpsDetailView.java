package com.example.ecommerce.dto;

import com.example.ecommerce.entity.PaymentNotifyLog;

import java.util.Collections;
import java.util.List;

public class PaymentOpsDetailView {
    private PaymentOpsView payment;
    private List<PaymentNotifyLog> notifyLogs;

    public PaymentOpsDetailView() {
    }

    public PaymentOpsDetailView(PaymentOpsView payment, List<PaymentNotifyLog> notifyLogs) {
        this.payment = payment;
        this.notifyLogs = notifyLogs == null ? Collections.emptyList() : notifyLogs;
    }

    public PaymentOpsView getPayment() { return payment; }
    public void setPayment(PaymentOpsView payment) { this.payment = payment; }
    public List<PaymentNotifyLog> getNotifyLogs() { return notifyLogs; }
    public void setNotifyLogs(List<PaymentNotifyLog> notifyLogs) { this.notifyLogs = notifyLogs; }
}
