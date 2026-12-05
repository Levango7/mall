-- 部分退款：同一支付单可以有多笔成功退款，但只能有一笔待审批/退款中，
-- 从而允许"退款成功后继续申请剩余金额"，同时防止并发在途申请造成超额。

DROP INDEX uk_refund_payment_active;

CREATE UNIQUE INDEX uk_refund_payment_inflight
    ON refund(payment_id) WHERE status IN (0, 1);
