-- 将演示商品的远程占位图替换为本地静态资源，避免离线或受限网络下图片加载失败。
UPDATE product
SET image = 'images/product-placeholder.svg'
WHERE image LIKE 'https://via.placeholder.com/%';
