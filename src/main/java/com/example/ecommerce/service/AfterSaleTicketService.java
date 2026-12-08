package com.example.ecommerce.service;

import com.example.ecommerce.dto.AfterSaleTicketRequest;
import com.example.ecommerce.dto.AfterSaleTicketView;
import com.example.ecommerce.dto.PageView;

import java.util.List;

public interface AfterSaleTicketService {
    AfterSaleTicketView create(Long userId, AfterSaleTicketRequest request);

    List<AfterSaleTicketView> listForBuyer(Long userId, Long orderId);

    AfterSaleTicketView detail(Long userId, boolean admin, String ticketNo);

    AfterSaleTicketView cancel(Long userId, String ticketNo);

    AfterSaleTicketView requestPlatformIntervention(Long userId, String ticketNo, String reason);

    PageView<AfterSaleTicketView> adminList(int page, int size, Integer status, Integer type, String keyword);

    AfterSaleTicketView approve(String ticketNo, String remark);

    AfterSaleTicketView reject(String ticketNo, String remark);

    AfterSaleTicketView complete(String ticketNo, String remark);
}
