-- 支付运营：异常支付单人工处理标记与对账查询索引
ALTER TABLE payment ADD COLUMN review_status INT NOT NULL DEFAULT 0;
ALTER TABLE payment ADD COLUMN review_remark VARCHAR(200);
ALTER TABLE payment ADD COLUMN reviewed_by BIGINT;
ALTER TABLE payment ADD COLUMN reviewed_time TIMESTAMP;

CREATE INDEX idx_payment_status_time ON payment(status, create_time);
CREATE INDEX idx_payment_paid_time ON payment(paid_time);
CREATE INDEX idx_refund_finish_time ON refund(status, finish_time);
