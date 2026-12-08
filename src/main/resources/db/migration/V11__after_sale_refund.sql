-- ============================================================================
-- V11：按订单明细的售后退款与退货流程
--
-- 兼容性约定：
-- 1. 旧退款单仍是金额模式（itemized=FALSE），历史有退款的订单 refund_mode=1；
-- 2. 不把历史金额退款强行拆分到订单明细；
-- 3. 新增状态 6 待买家退货、7 待商家收货，原 0-5 状态含义不变；
-- 4. 历史优惠分摊按订单明细原价比例、以“分”为单位做最大余数法回填。
-- ============================================================================

-- ----------------------------------------------------------------------------
-- 一、订单明细：优惠分摊与累计退款
-- ----------------------------------------------------------------------------
ALTER TABLE order_item ADD COLUMN discount_amount DECIMAL(10,2) NOT NULL DEFAULT 0;
ALTER TABLE order_item ADD COLUMN refunded_quantity INT NOT NULL DEFAULT 0;
ALTER TABLE order_item ADD COLUMN refunded_amount DECIMAL(10,2) NOT NULL DEFAULT 0;

COMMENT ON COLUMN order_item.discount_amount IS '该明细分摊的订单优惠，单位元；新建订单时按券适用范围分摊';
COMMENT ON COLUMN order_item.refunded_quantity IS '明细模式下累计退款成功数量';
COMMENT ON COLUMN order_item.refunded_amount IS '明细模式下累计退款成功净金额（原价-分摊优惠）';

-- 以“分”为单位进行最大余数法分配，保证：
-- A. 每项分摊为整数分且不超过该明细原价；
-- B. 同一订单分摊之和恰好等于订单优惠总额；
-- C. 余数按小数部分从大到小、同余数按明细 ID 顺序每一项补 1 分。
WITH item_base AS (
    SELECT oi.id AS order_item_id,
           oi.order_id,
           ROUND(o.discount_amount * 100)::bigint AS discount_cents,
           ROUND(oi.price * oi.quantity * 100)::bigint AS gross_cents,
           SUM(ROUND(oi.price * oi.quantity * 100)::bigint)
               OVER (PARTITION BY oi.order_id) AS total_gross_cents
    FROM order_item oi
    JOIN "order" o ON o.id = oi.order_id
    WHERE o.discount_amount > 0
), allocated AS (
    SELECT order_item_id,
           order_id,
           discount_cents,
           gross_cents,
           CASE
               WHEN total_gross_cents <= 0 OR discount_cents <= 0 THEN 0
               ELSE FLOOR(discount_cents::numeric * gross_cents / total_gross_cents)::bigint
           END AS base_cents,
           CASE
               WHEN total_gross_cents <= 0 OR discount_cents <= 0 THEN 0
               ELSE discount_cents::numeric * gross_cents / total_gross_cents
                    - FLOOR(discount_cents::numeric * gross_cents / total_gross_cents)
           END AS fraction
    FROM item_base
), ranked AS (
    SELECT a.*,
           ROW_NUMBER() OVER (PARTITION BY order_id ORDER BY fraction DESC, order_item_id) AS rn,
           COALESCE(SUM(base_cents) OVER (PARTITION BY order_id), 0) AS allocated_base_cents
    FROM allocated a
), remainder AS (
    SELECT r.*,
           discount_cents - allocated_base_cents AS remainder_cents
    FROM ranked r
)
UPDATE order_item oi
SET discount_amount = ROUND((
    r.base_cents + CASE WHEN r.rn <= GREATEST(r.remainder_cents, 0) THEN 1 ELSE 0 END
)::numeric / 100, 2)
FROM remainder r
WHERE oi.id = r.order_item_id;

ALTER TABLE order_item
    ADD CONSTRAINT ck_order_item_discount
        CHECK (discount_amount >= 0 AND discount_amount <= price * quantity),
    ADD CONSTRAINT ck_order_item_refunded_quantity
        CHECK (refunded_quantity >= 0 AND refunded_quantity <= quantity),
    ADD CONSTRAINT ck_order_item_refunded_amount
        CHECK (refunded_amount >= 0);

-- ----------------------------------------------------------------------------
-- 二、订单：退款模式
-- ----------------------------------------------------------------------------
ALTER TABLE "order" ADD COLUMN refund_mode SMALLINT;

UPDATE "order" o
SET refund_mode = 1
WHERE EXISTS (SELECT 1 FROM refund r WHERE r.order_id = o.id);

COMMENT ON COLUMN "order".refund_mode IS 'NULL 未发生退款；1 金额兼容模式；2 明细模式。首笔申请后固定，不可混用';

ALTER TABLE "order"
    ADD CONSTRAINT ck_order_refund_mode CHECK (refund_mode IN (1, 2));

-- ----------------------------------------------------------------------------
-- 三、退款单：类型、明细模式、退货与库存幂等标记
-- ----------------------------------------------------------------------------
ALTER TABLE refund ADD COLUMN refund_type SMALLINT NOT NULL DEFAULT 1;
ALTER TABLE refund ADD COLUMN itemized BOOLEAN NOT NULL DEFAULT FALSE;
ALTER TABLE refund ADD COLUMN stock_restored BOOLEAN NOT NULL DEFAULT FALSE;
ALTER TABLE refund ADD COLUMN return_recipient_name VARCHAR(50);
ALTER TABLE refund ADD COLUMN return_phone VARCHAR(20);
ALTER TABLE refund ADD COLUMN return_address VARCHAR(200);
ALTER TABLE refund ADD COLUMN return_shipping_company VARCHAR(50);
ALTER TABLE refund ADD COLUMN return_shipping_no VARCHAR(64);
ALTER TABLE refund ADD COLUMN return_ship_time TIMESTAMP;
ALTER TABLE refund ADD COLUMN return_receive_time TIMESTAMP;

-- 历史成功单按“已完成整单处理”看待，禁止迁移后重复回补；
-- 金额兼容模式的后续行为仍由原 RefundServiceImpl 分支控制。
UPDATE refund SET stock_restored = TRUE WHERE status = 2;

COMMENT ON COLUMN refund.refund_type IS '1 仅退款，2 退货退款';
COMMENT ON COLUMN refund.itemized IS '是否按 refund_item 明细申请；旧金额单为 FALSE';
COMMENT ON COLUMN refund.stock_restored IS '本退款单是否已执行库存回补，用于成功回调幂等';
COMMENT ON COLUMN refund.return_recipient_name IS '商家同意退货时的退货收件人快照';
COMMENT ON COLUMN refund.return_phone IS '退货联系电话快照';
COMMENT ON COLUMN refund.return_address IS '退货地址快照';
COMMENT ON COLUMN refund.return_shipping_company IS '买家填写的退回物流公司';
COMMENT ON COLUMN refund.return_shipping_no IS '买家填写的退回运单号';
COMMENT ON COLUMN refund.return_ship_time IS '买家退回发货时间';
COMMENT ON COLUMN refund.return_receive_time IS '商家确认收到退货时间';

ALTER TABLE refund
    ADD CONSTRAINT ck_refund_type CHECK (refund_type IN (1, 2)),
    ADD CONSTRAINT ck_refund_status_extended CHECK (status BETWEEN 0 AND 7);

-- ----------------------------------------------------------------------------
-- 四、退款明细
-- ----------------------------------------------------------------------------
CREATE TABLE refund_item (
    id BIGINT GENERATED BY DEFAULT AS IDENTITY PRIMARY KEY,
    refund_id BIGINT NOT NULL REFERENCES refund(id),
    order_item_id BIGINT NOT NULL REFERENCES order_item(id),
    quantity INT NOT NULL,
    gross_amount DECIMAL(10,2) NOT NULL,
    discount_amount DECIMAL(10,2) NOT NULL,
    refund_amount DECIMAL(10,2) NOT NULL,
    create_time TIMESTAMP NOT NULL,
    CONSTRAINT uk_refund_item UNIQUE (refund_id, order_item_id),
    CONSTRAINT ck_refund_item_quantity CHECK (quantity > 0),
    CONSTRAINT ck_refund_item_amount CHECK (
        gross_amount >= 0
        AND discount_amount >= 0
        AND discount_amount <= gross_amount
        AND refund_amount >= 0
        AND refund_amount = gross_amount - discount_amount
    )
);

COMMENT ON TABLE refund_item IS '退款单对应的订单明细、数量与金额快照；仅明细模式写入';
COMMENT ON COLUMN refund_item.gross_amount IS '本次数量对应的成交原价小计';
COMMENT ON COLUMN refund_item.discount_amount IS '本次数量分摊/释放的优惠金额';
COMMENT ON COLUMN refund_item.refund_amount IS '本次数量实际退款金额 = gross - discount';

CREATE INDEX idx_refund_item_refund ON refund_item(refund_id);
CREATE INDEX idx_refund_item_order_item ON refund_item(order_item_id);

-- ----------------------------------------------------------------------------
-- 五、在途售后唯一索引：覆盖待退货与待收货
-- ----------------------------------------------------------------------------
DROP INDEX uk_refund_payment_inflight;
CREATE UNIQUE INDEX uk_refund_payment_inflight
    ON refund(payment_id) WHERE status IN (0, 1, 6, 7);
