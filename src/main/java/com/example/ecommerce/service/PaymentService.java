package com.example.ecommerce.service;

import com.example.ecommerce.dto.PaymentCreateRequest;
import com.example.ecommerce.dto.PaymentNotifyResult;
import com.example.ecommerce.dto.PaymentView;
import com.example.ecommerce.payment.PaymentNotification;
import com.example.ecommerce.payment.PaymentUrls;

import java.util.Map;

public interface PaymentService {
    PaymentView create(Long userId, PaymentCreateRequest request, PaymentUrls urls);

    String cashierHtml(Long userId, String paymentNo, PaymentUrls urls, String csrfToken);

    PaymentView detail(Long userId, boolean admin, String paymentNo);

    PaymentView sync(Long userId, boolean admin, String paymentNo);

    PaymentNotifyResult handleNotify(Map<String, String> params);

    PaymentNotifyResult handleNotification(PaymentNotification notification);

    String handleReturn(Map<String, String> params, PaymentUrls urls);

    void mockConfirm(Long userId, String paymentNo, PaymentUrls urls);

    void closePendingByOrderId(Long orderId);
}
