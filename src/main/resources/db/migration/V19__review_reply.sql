-- 商家回复商品评价（管理端回复，公开展示）
ALTER TABLE product_review
    ADD COLUMN reply_content VARCHAR(300),
    ADD COLUMN reply_time TIMESTAMP;
