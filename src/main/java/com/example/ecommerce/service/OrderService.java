package com.example.ecommerce.service;

import com.example.ecommerce.dto.CreateOrderRequest;
import com.example.ecommerce.dto.OrderCreateView;
import com.example.ecommerce.dto.OrderDetailView;
import com.example.ecommerce.dto.PageView;
import com.example.ecommerce.dto.UpdateOrderAddressRequest;

import java.util.List;

public interface OrderService {
    OrderDetailView getForUser(Long userId, Long orderId, boolean admin);
    List<OrderDetailView> listForUser(Long userId, boolean admin);

    /** 分页查询；管理员可查看全部订单并按用户过滤 */
    PageView<OrderDetailView> pageForUser(Long userId, boolean admin, int page, int size,
                                          Integer status, Long userIdFilter);

    OrderCreateView createFromCart(Long userId, CreateOrderRequest request);

    /** 待支付订单修改收货信息 */
    OrderDetailView updateAddress(Long userId, Long orderId, UpdateOrderAddressRequest request);

    /** 再次购买：将订单商品重新加入购物车，返回成功加入数量 */
    int rebuy(Long userId, Long orderId);

    /** 用户删除终态订单（软删除） */
    void deleteForUser(Long userId, Long orderId);

    OrderDetailView changeStatus(Long userId, boolean admin, Long orderId, String action);

    /** 发货时可附带物流公司与运单号 */
    OrderDetailView changeStatus(Long userId, boolean admin, Long orderId, String action,
                                 String shippingCompany, String shippingNo);
}
