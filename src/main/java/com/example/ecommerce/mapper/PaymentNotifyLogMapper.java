package com.example.ecommerce.mapper;

import com.example.ecommerce.entity.PaymentNotifyLog;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface PaymentNotifyLogMapper {
    void insert(PaymentNotifyLog log);
}
