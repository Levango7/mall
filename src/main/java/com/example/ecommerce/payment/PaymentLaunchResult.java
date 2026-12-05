package com.example.ecommerce.payment;

public class PaymentLaunchResult {
    private final String payUrl;
    private final String formHtml;

    public PaymentLaunchResult(String payUrl, String formHtml) {
        this.payUrl = payUrl;
        this.formHtml = formHtml;
    }

    public String getPayUrl() { return payUrl; }
    public String getFormHtml() { return formHtml; }
}
