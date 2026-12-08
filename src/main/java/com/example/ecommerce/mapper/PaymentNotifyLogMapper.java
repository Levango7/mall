package com.example.ecommerce.mapper;

import com.example.ecommerce.entity.PaymentNotifyLog;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

@Mapper
public interface PaymentNotifyLogMapper {
    void insert(PaymentNotifyLog log);

    /** 查询支付单最近的回调审计记录，供运营排查异常单 */
    List<PaymentNotifyLog> findByPaymentNo(@Param("paymentNo") String paymentNo,
                                           @Param("limit") int limit);
}
