-- 为演示商品配置本地插画，避免统一占位图，同时保证离线可用。
UPDATE product
SET image = CASE id
    WHEN 1 THEN 'images/products/iphone-14-pro.svg'
    WHEN 2 THEN 'images/products/macbook-pro-16.svg'
    WHEN 3 THEN 'images/products/airpods-pro-2.svg'
    WHEN 4 THEN 'images/products/ipad-pro-12-9.svg'
    WHEN 5 THEN 'images/products/apple-watch-series-8.svg'
    WHEN 6 THEN 'images/products/magic-keyboard.svg'
    WHEN 7 THEN 'images/products/magsafe-charger.svg'
    WHEN 8 THEN 'images/products/usb-c-adapter.svg'
    ELSE image
END
WHERE id BETWEEN 1 AND 8;
