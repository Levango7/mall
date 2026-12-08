-- 订单超时关单扫描索引：按状态 + 创建时间定位待支付超时订单
CREATE INDEX idx_order_status_create_time ON "order"(status, create_time);
