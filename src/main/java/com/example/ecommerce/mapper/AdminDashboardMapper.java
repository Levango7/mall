package com.example.ecommerce.mapper;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.Map;

@Mapper
public interface AdminDashboardMapper {
    /** 一次查询聚合经营概览全部计数指标，避免管理端首页 17 次独立 COUNT 查询 */
    Map<String, Object> countOverview(@Param("lowStockThreshold") int lowStockThreshold);
}
