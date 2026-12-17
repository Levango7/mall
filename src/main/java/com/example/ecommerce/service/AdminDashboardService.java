package com.example.ecommerce.service;

import com.example.ecommerce.dto.AdminDashboardView;

/** 管理端经营概览：只读汇总各业务运营数据 */
public interface AdminDashboardService {
    AdminDashboardView getOverview();
}
