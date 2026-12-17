-- ============================================================================
-- V20：检索与分页查询性能索引（增量，仅索引与扩展，不修改业务数据结构）
--
-- 1. pg_trgm 扩展支撑商品/评价的 ILIKE '%关键字%' 模糊搜索，避免全表扫描；
-- 2. 商品列表按状态、价格、上架时间排序的复合索引；
-- 3. 订单按软删除过滤后的用户/状态/时间分页索引（部分索引减小体积）；
-- 4. 购物车最近操作排序、退款/支付管理列表时间倒序索引。
-- 说明：pg_trgm 在 PostgreSQL 13+ 为 trusted 扩展，数据库所有者可直接创建。
-- ============================================================================

CREATE EXTENSION IF NOT EXISTS pg_trgm;

-- 商品搜索与 C 端/管理端列表排序
CREATE INDEX idx_product_search_name ON product USING gin (name gin_trgm_ops);
CREATE INDEX idx_product_search_description ON product USING gin (description gin_trgm_ops);
CREATE INDEX idx_product_status_id ON product(status, id DESC);
CREATE INDEX idx_product_status_price ON product(status, price, id DESC);
CREATE INDEX idx_product_status_create ON product(status, create_time DESC, id DESC);

-- 订单列表仅查询未删除订单，使用部分索引覆盖用户/状态/时间筛选与倒序分页
CREATE INDEX idx_order_active_user_status_time
    ON "order" (user_id, status, create_time DESC, id DESC)
    WHERE deleted_by_user = FALSE;
CREATE INDEX idx_order_active_status_time
    ON "order" (status, create_time DESC, id DESC)
    WHERE deleted_by_user = FALSE;
CREATE INDEX idx_order_active_time
    ON "order" (create_time DESC, id DESC)
    WHERE deleted_by_user = FALSE;

-- 购物车按最近操作倒序展示
CREATE INDEX idx_cart_user_update ON cart(user_id, update_time DESC, id DESC);

-- 退款/支付列表按创建时间倒序
CREATE INDEX idx_refund_created ON refund(create_time DESC, id DESC);
CREATE INDEX idx_refund_status_created ON refund(status, create_time DESC, id DESC);
CREATE INDEX idx_payment_created ON payment(create_time DESC, id DESC);
CREATE INDEX idx_payment_provider_status_created
    ON payment(provider, status, create_time DESC, id DESC);

-- 评价内容关键字搜索与管理端列表
CREATE INDEX idx_product_review_search_content ON product_review USING gin (content gin_trgm_ops);
CREATE INDEX idx_product_review_admin ON product_review(status, create_time DESC, id DESC);
