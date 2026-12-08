-- ============================================================================
-- V17：售后平台介入（增量）
--
-- 买家在售后待审批、被拒绝或退货流程中可申请平台介入；
-- 管理员工作台通过标记与原因了解争议，后续线下处理。
-- ============================================================================

ALTER TABLE refund ADD COLUMN platform_intervened BOOLEAN NOT NULL DEFAULT FALSE;
ALTER TABLE refund ADD COLUMN platform_reason VARCHAR(200);
ALTER TABLE refund ADD COLUMN platform_time TIMESTAMP;

COMMENT ON COLUMN refund.platform_intervened IS '买家是否已申请平台介入';
COMMENT ON COLUMN refund.platform_reason IS '买家申请平台介入的原因';
COMMENT ON COLUMN refund.platform_time IS '申请平台介入时间';

CREATE INDEX idx_refund_platform_intervened
    ON refund(platform_intervened, create_time DESC);
