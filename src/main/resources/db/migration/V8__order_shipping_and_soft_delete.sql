-- 订单模块增强：发货信息、完成时间与用户软删除标记
ALTER TABLE "order"
    ADD COLUMN IF NOT EXISTS shipping_company VARCHAR(50),
    ADD COLUMN IF NOT EXISTS shipping_no VARCHAR(64),
    ADD COLUMN IF NOT EXISTS ship_time TIMESTAMP,
    ADD COLUMN IF NOT EXISTS complete_time TIMESTAMP,
    ADD COLUMN IF NOT EXISTS deleted_by_user BOOLEAN NOT NULL DEFAULT FALSE;

COMMENT ON COLUMN "order".shipping_company IS '物流公司';
COMMENT ON COLUMN "order".shipping_no IS '运单号';
COMMENT ON COLUMN "order".ship_time IS '发货时间';
COMMENT ON COLUMN "order".complete_time IS '完成时间';
COMMENT ON COLUMN "order".deleted_by_user IS '用户是否已删除（软删除，仅隐藏于用户视角）';

CREATE INDEX IF NOT EXISTS idx_order_page_user ON "order" (user_id, create_time DESC);
CREATE INDEX IF NOT EXISTS idx_order_page_status ON "order" (status, create_time DESC);
