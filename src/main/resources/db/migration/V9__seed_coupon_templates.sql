-- ============================================================================
-- V9：演示优惠券模板种子数据
--
-- 目的：让领券中心、结算页选券和管理端券管理在全新环境中开箱可用。
-- 全部为全场券，领取后在限定天数内有效；管理端可停用或继续新增。
-- ============================================================================

INSERT INTO coupon_template (
    name, coupon_type, threshold_amount, discount_amount, discount_rate,
    max_discount_amount, scope_type, total_quantity, issued_quantity, used_quantity,
    per_user_limit, receive_start_time, receive_end_time, validity_type,
    valid_start_time, valid_end_time, valid_days, status, description,
    create_time, update_time
) VALUES
(
    '新人无门槛 5 元券', 1, 0.00, 5.00, NULL,
    NULL, 1, 500, 0, 0,
    1, CURRENT_TIMESTAMP - INTERVAL '1 day', CURRENT_TIMESTAMP + INTERVAL '90 days', 2,
    NULL, NULL, 15, 1, '全场通用，领取后 15 天内有效',
    CURRENT_TIMESTAMP, CURRENT_TIMESTAMP
),
(
    '满 100 减 10 券', 1, 100.00, 10.00, NULL,
    NULL, 1, 1000, 0, 0,
    1, CURRENT_TIMESTAMP - INTERVAL '1 day', CURRENT_TIMESTAMP + INTERVAL '30 days', 2,
    NULL, NULL, 30, 1, '全场通用，满 100 元可用',
    CURRENT_TIMESTAMP, CURRENT_TIMESTAMP
),
(
    '满 200 减 30 券', 1, 200.00, 30.00, NULL,
    NULL, 1, 500, 0, 0,
    1, CURRENT_TIMESTAMP - INTERVAL '1 day', CURRENT_TIMESTAMP + INTERVAL '30 days', 2,
    NULL, NULL, 30, 1, '全场通用，满 200 元可用',
    CURRENT_TIMESTAMP, CURRENT_TIMESTAMP
),
(
    '全场 9 折券（最高减 50）', 2, 200.00, NULL, 0.9000,
    50.00, 1, 300, 0, 0,
    2, CURRENT_TIMESTAMP - INTERVAL '1 day', CURRENT_TIMESTAMP + INTERVAL '30 days', 2,
    NULL, NULL, 30, 1, '满 200 元可用，最高优惠 50 元',
    CURRENT_TIMESTAMP, CURRENT_TIMESTAMP
);
