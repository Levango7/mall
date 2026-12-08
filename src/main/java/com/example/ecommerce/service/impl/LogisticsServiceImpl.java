package com.example.ecommerce.service.impl;

import com.example.ecommerce.common.BusinessException;
import com.example.ecommerce.dto.LogisticsTraceView;
import com.example.ecommerce.dto.OrderLogisticsView;
import com.example.ecommerce.entity.Order;
import com.example.ecommerce.mapper.OrderMapper;
import com.example.ecommerce.service.LogisticsService;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.Date;
import java.util.List;

@Service
public class LogisticsServiceImpl implements LogisticsService {
    private static final long HOUR = 3600_000L;

    private final OrderMapper orderMapper;

    public LogisticsServiceImpl(OrderMapper orderMapper) {
        this.orderMapper = orderMapper;
    }

    @Override
    public OrderLogisticsView get(Long userId, Long orderId, boolean admin) {
        Order order = orderMapper.findById(orderId);
        if (order == null || (!admin && !order.getUserId().equals(userId))) {
            throw BusinessException.notFound("订单不存在或无权查看");
        }
        if (order.getShippingNo() == null || order.getShippingNo().trim().isEmpty()) {
            throw BusinessException.conflict("ORDER_NOT_SHIPPED", "订单尚未发货，暂无物流信息");
        }

        Date base = order.getShipTime() != null ? order.getShipTime() : order.getCreateTime();
        if (base == null) {
            base = new Date();
        }
        boolean completed = order.getStatus() != null && order.getStatus() == 3;
        Date signedAt = order.getCompleteTime() != null ? order.getCompleteTime()
                : addHours(base, 48);
        Date now = new Date();

        List<LogisticsTraceView> traces = new ArrayList<>();
        String company = order.getShippingCompany() == null || order.getShippingCompany().trim().isEmpty()
                ? "快递" : order.getShippingCompany().trim();
        traces.add(new LogisticsTraceView(base, "已揽收",
                "包裹已由" + company + "揽收，运单号 " + order.getShippingNo().trim()));

        Date transportAt = addHours(base, 6);
        if (completed || !now.before(transportAt)) {
            traces.add(new LogisticsTraceView(earlier(transportAt, signedAt), "运输中",
                    "包裹已到达转运中心，正在发往收货城市"));
        }
        Date deliveringAt = addHours(base, 24);
        if (completed || !now.before(deliveringAt)) {
            traces.add(new LogisticsTraceView(earlier(deliveringAt, signedAt), "派送中",
                    "快递员正在派送，请保持电话畅通"));
        }
        if (completed) {
            traces.add(new LogisticsTraceView(signedAt, "已签收",
                    "包裹已签收，感谢使用青屿商城"));
        }
        traces.sort(Comparator.comparing(LogisticsTraceView::getTime)
                .thenComparing(LogisticsTraceView::getStatus));

        OrderLogisticsView view = new OrderLogisticsView();
        view.setOrderId(order.getId());
        view.setOrderNo(order.getOrderNo());
        view.setShippingCompany(order.getShippingCompany());
        view.setShippingNo(order.getShippingNo());
        view.setShipTime(order.getShipTime());
        view.setCompleteTime(order.getCompleteTime());
        view.setOrderStatus(order.getStatus());
        view.setTraces(traces);
        view.setCurrentStatus(traces.isEmpty() ? null : traces.get(traces.size() - 1).getStatus());
        return view;
    }

    private Date addHours(Date base, int hours) {
        return new Date(base.getTime() + hours * HOUR);
    }

    /** 已完成订单的中间节点不能晚于签收时间 */
    private Date earlier(Date candidate, Date limit) {
        return candidate.before(limit) ? candidate : new Date(Math.max(limit.getTime() - 60_000L, 0L));
    }
}
