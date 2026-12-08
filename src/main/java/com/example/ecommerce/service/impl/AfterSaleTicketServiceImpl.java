package com.example.ecommerce.service.impl;

import com.example.ecommerce.common.BusinessException;
import com.example.ecommerce.dto.AfterSaleTicketRequest;
import com.example.ecommerce.dto.AfterSaleTicketStatus;
import com.example.ecommerce.dto.AfterSaleTicketType;
import com.example.ecommerce.dto.AfterSaleTicketView;
import com.example.ecommerce.dto.OrderStatus;
import com.example.ecommerce.dto.PageView;
import com.example.ecommerce.entity.AfterSaleTicket;
import com.example.ecommerce.entity.Order;
import com.example.ecommerce.entity.OrderItem;
import com.example.ecommerce.mapper.AfterSaleTicketMapper;
import com.example.ecommerce.mapper.OrderItemMapper;
import com.example.ecommerce.mapper.OrderMapper;
import com.example.ecommerce.service.AfterSaleTicketService;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Collections;
import java.util.List;
import java.util.UUID;

@Service
public class AfterSaleTicketServiceImpl implements AfterSaleTicketService {
    private static final int MAX_PAGE_SIZE = 50;
    private static final int MAX_REASON_LENGTH = 200;
    private static final int MAX_REMARK_LENGTH = 200;
    private static final int MAX_KEYWORD_LENGTH = 64;

    private final AfterSaleTicketMapper ticketMapper;
    private final OrderMapper orderMapper;
    private final OrderItemMapper orderItemMapper;

    public AfterSaleTicketServiceImpl(AfterSaleTicketMapper ticketMapper,
                                      OrderMapper orderMapper,
                                      OrderItemMapper orderItemMapper) {
        this.ticketMapper = ticketMapper;
        this.orderMapper = orderMapper;
        this.orderItemMapper = orderItemMapper;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public AfterSaleTicketView create(Long userId, AfterSaleTicketRequest request) {
        if (request == null || request.getOrderItemId() == null) {
            throw BusinessException.badRequest("订单明细不能为空");
        }
        if (!AfterSaleTicketType.isSupported(request.getType())) {
            throw BusinessException.badRequest("售后类型不支持，仅支持换货或维修");
        }
        int quantity = request.getQuantity() == null ? 0 : request.getQuantity();
        if (quantity <= 0) {
            throw BusinessException.badRequest("申请数量必须大于 0");
        }
        String reason = requireReason(request.getReason());

        OrderItem item = orderItemMapper.findById(request.getOrderItemId());
        if (item == null) {
            throw BusinessException.notFound("订单明细不存在或无权申请");
        }
        Order order = orderMapper.findById(item.getOrderId());
        if (order == null || order.getUserId() == null || !order.getUserId().equals(userId)) {
            throw BusinessException.notFound("订单明细不存在或无权申请");
        }
        int orderStatus = order.getStatus() == null ? -1 : order.getStatus();
        if (orderStatus != OrderStatus.SHIPPED && orderStatus != OrderStatus.COMPLETED) {
            throw BusinessException.conflict("ORDER_STATUS_NOT_ALLOWED",
                    "仅已发货或已完成订单可以申请换货或维修");
        }
        int itemQuantity = item.getQuantity() == null ? 0 : item.getQuantity();
        int refunded = item.getRefundedQuantity() == null ? 0 : item.getRefundedQuantity();
        int remaining = Math.max(0, itemQuantity - refunded);
        if (remaining <= 0) {
            throw BusinessException.conflict("AFTER_SALE_NOT_ALLOWED",
                    "该商品已全额退款，无法申请换货或维修");
        }
        if (quantity > remaining) {
            throw BusinessException.badRequest("申请数量不能超过可售后数量（剩余 " + remaining + " 件）");
        }
        if (ticketMapper.findActiveByOrderItemId(item.getId()) != null) {
            throw BusinessException.conflict("AFTER_SALE_EXISTS",
                    "该商品已有处理中的换货或维修申请");
        }

        AfterSaleTicket ticket = new AfterSaleTicket();
        ticket.setTicketNo(generateTicketNo());
        ticket.setOrderId(order.getId());
        ticket.setOrderItemId(item.getId());
        ticket.setUserId(userId);
        ticket.setType(request.getType());
        ticket.setQuantity(quantity);
        ticket.setReason(reason);
        ticket.setStatus(AfterSaleTicketStatus.PENDING);
        try {
            ticketMapper.insert(ticket);
        } catch (DuplicateKeyException ex) {
            // 并发重复提交由部分唯一索引兜底
            throw BusinessException.conflict("AFTER_SALE_EXISTS",
                    "该商品已有处理中的换货或维修申请");
        }
        return requireView(ticket.getTicketNo());
    }

    @Override
    public List<AfterSaleTicketView> listForBuyer(Long userId, Long orderId) {
        if (orderId == null) {
            List<AfterSaleTicketView> views = ticketMapper.findViewsByUserId(userId);
            return views == null ? Collections.emptyList() : views;
        }
        Order order = orderMapper.findById(orderId);
        if (order == null || order.getUserId() == null || !order.getUserId().equals(userId)) {
            throw BusinessException.notFound("订单不存在或无权查看");
        }
        List<AfterSaleTicketView> views = ticketMapper.findViewsByOrderIdAndUserId(orderId, userId);
        return views == null ? Collections.emptyList() : views;
    }

    @Override
    public AfterSaleTicketView detail(Long userId, boolean admin, String ticketNo) {
        AfterSaleTicket ticket = requireTicket(ticketNo);
        if (!admin && !ticket.getUserId().equals(userId)) {
            throw BusinessException.notFound("售后工单不存在或无权查看");
        }
        return requireView(ticketNo);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public AfterSaleTicketView cancel(Long userId, String ticketNo) {
        AfterSaleTicket ticket = requireTicket(ticketNo);
        if (!ticket.getUserId().equals(userId)) {
            throw BusinessException.notFound("售后工单不存在或无权操作");
        }
        if (!Integer.valueOf(AfterSaleTicketStatus.PENDING).equals(ticket.getStatus())) {
            throw BusinessException.conflict("AFTER_SALE_STATUS_CHANGED", "只有待处理的工单可以取消");
        }
        return transition(ticketNo, AfterSaleTicketStatus.PENDING, AfterSaleTicketStatus.CANCELLED,
                null, false, false);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public AfterSaleTicketView requestPlatformIntervention(Long userId, String ticketNo, String reason) {
        String value = reason == null ? "" : reason.trim();
        if (value.isEmpty()) {
            throw BusinessException.badRequest("请填写申请平台介入的原因");
        }
        if (value.length() > MAX_REASON_LENGTH) {
            throw BusinessException.badRequest("原因不能超过 " + MAX_REASON_LENGTH + " 个字符");
        }
        AfterSaleTicket ticket = requireTicket(ticketNo);
        if (!ticket.getUserId().equals(userId)) {
            throw BusinessException.notFound("售后工单不存在或无权操作");
        }
        if (Boolean.TRUE.equals(ticket.getPlatformIntervened())) {
            throw BusinessException.conflict("PLATFORM_INTERVENED", "已申请平台介入，请勿重复提交");
        }
        int status = ticket.getStatus() == null ? -1 : ticket.getStatus();
        if (status != AfterSaleTicketStatus.PENDING && status != AfterSaleTicketStatus.REJECTED) {
            throw BusinessException.conflict("PLATFORM_NOT_ALLOWED", "当前状态不可申请平台介入");
        }
        int updated = ticketMapper.markPlatformIntervened(ticket.getId(), value);
        if (updated == 0) {
            throw BusinessException.conflict("PLATFORM_INTERVENED", "已申请平台介入或状态已变更，请刷新后重试");
        }
        return requireView(ticketNo);
    }

    @Override
    public PageView<AfterSaleTicketView> adminList(int page, int size, Integer status,
                                                   Integer type, String keyword) {
        if (page < 1) {
            throw BusinessException.badRequest("页码必须大于 0");
        }
        if (size < 1 || size > MAX_PAGE_SIZE) {
            throw BusinessException.badRequest("每页数量应在 1-" + MAX_PAGE_SIZE + " 之间");
        }
        if (status != null && (status < AfterSaleTicketStatus.PENDING || status > AfterSaleTicketStatus.CANCELLED)) {
            throw BusinessException.badRequest("售后状态不合法");
        }
        if (type != null && !AfterSaleTicketType.isSupported(type)) {
            throw BusinessException.badRequest("售后类型不合法");
        }
        String keywordValue = keyword == null ? null : keyword.trim();
        if (keywordValue != null && keywordValue.length() > MAX_KEYWORD_LENGTH) {
            throw BusinessException.badRequest("关键字不能超过 " + MAX_KEYWORD_LENGTH + " 个字符");
        }
        if (keywordValue != null && keywordValue.isEmpty()) {
            keywordValue = null;
        }
        long total = ticketMapper.countForAdmin(status, type, keywordValue);
        List<AfterSaleTicketView> items = total == 0
                ? Collections.emptyList()
                : ticketMapper.findPageForAdmin(status, type, keywordValue, (page - 1) * size, size);
        return new PageView<>(items, page, size, total);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public AfterSaleTicketView approve(String ticketNo, String remark) {
        requireTicket(ticketNo);
        return transition(ticketNo, AfterSaleTicketStatus.PENDING, AfterSaleTicketStatus.APPROVED,
                normalizeRemark(remark), true, false);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public AfterSaleTicketView reject(String ticketNo, String remark) {
        requireTicket(ticketNo);
        return transition(ticketNo, AfterSaleTicketStatus.PENDING, AfterSaleTicketStatus.REJECTED,
                normalizeRemark(remark), true, false);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public AfterSaleTicketView complete(String ticketNo, String remark) {
        requireTicket(ticketNo);
        return transition(ticketNo, AfterSaleTicketStatus.APPROVED, AfterSaleTicketStatus.COMPLETED,
                normalizeRemark(remark), false, true);
    }

    private AfterSaleTicketView transition(String ticketNo, int expectedStatus, int targetStatus,
                                           String remark, boolean setAuditTime, boolean setCompleteTime) {
        AfterSaleTicket ticket = requireTicket(ticketNo);
        if (!Integer.valueOf(expectedStatus).equals(ticket.getStatus())) {
            throw BusinessException.conflict("AFTER_SALE_STATUS_CHANGED", "工单状态已变更，请刷新后重试");
        }
        int updated = ticketMapper.updateStatus(ticket.getId(), expectedStatus, targetStatus,
                remark, setAuditTime, setCompleteTime);
        if (updated == 0) {
            throw BusinessException.conflict("AFTER_SALE_STATUS_CHANGED", "工单状态已变更，请刷新后重试");
        }
        return requireView(ticketNo);
    }

    private AfterSaleTicket requireTicket(String ticketNo) {
        AfterSaleTicket ticket = ticketNo == null ? null : ticketMapper.findByTicketNo(ticketNo.trim());
        if (ticket == null) {
            throw BusinessException.notFound("售后工单不存在");
        }
        return ticket;
    }

    private AfterSaleTicketView requireView(String ticketNo) {
        AfterSaleTicketView view = ticketMapper.findViewByTicketNo(ticketNo);
        if (view == null) {
            throw BusinessException.notFound("售后工单不存在");
        }
        return view;
    }

    private String requireReason(String reason) {
        String value = normalizeReason(reason);
        if (value == null) {
            throw BusinessException.badRequest("请填写问题描述");
        }
        return value;
    }

    private String normalizeReason(String reason) {
        String value = reason == null ? "" : reason.trim();
        if (value.isEmpty()) {
            return null;
        }
        if (value.length() > MAX_REASON_LENGTH) {
            throw BusinessException.badRequest("问题描述不能超过 " + MAX_REASON_LENGTH + " 个字符");
        }
        return value;
    }

    private String normalizeRemark(String remark) {
        String value = remark == null ? "" : remark.trim();
        if (value.isEmpty()) {
            return null;
        }
        if (value.length() > MAX_REMARK_LENGTH) {
            throw BusinessException.badRequest("处理备注不能超过 " + MAX_REMARK_LENGTH + " 个字符");
        }
        return value;
    }

    private String generateTicketNo() {
        return "AS" + System.currentTimeMillis()
                + UUID.randomUUID().toString().replace("-", "").substring(0, 8).toUpperCase();
    }
}
