-- 初始化 8 条演示商品。显式指定 id 后必须推进序列，否则后续新增商品会主键冲突。

INSERT INTO product (id, name, description, price, stock, image, category_id, status, create_time, update_time)
VALUES
    (1, 'iPhone 14 Pro', '苹果手机，搭载 A16 处理器', 7999.00, 100, 'https://via.placeholder.com/300x200', 1, 1, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),
    (2, 'MacBook Pro 16', '苹果笔记本电脑，M2 芯片', 19999.00, 50, 'https://via.placeholder.com/300x200', 2, 1, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),
    (3, 'AirPods Pro 2', '苹果无线蓝牙耳机，主动降噪', 1899.00, 200, 'https://via.placeholder.com/300x200', 3, 1, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),
    (4, 'iPad Pro 12.9', '苹果平板电脑，M2 芯片', 8999.00, 80, 'https://via.placeholder.com/300x200', 4, 1, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),
    (5, 'Apple Watch Series 8', '苹果智能手表，健康监测', 2999.00, 150, 'https://via.placeholder.com/300x200', 5, 1, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),
    (6, 'Magic Keyboard', '适用于 iPad 的妙控键盘', 2399.00, 75, 'https://via.placeholder.com/300x200', 4, 1, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),
    (7, 'MagSafe 充电器', '磁吸无线充电器', 329.00, 300, 'https://via.placeholder.com/300x200', 3, 1, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),
    (8, 'USB-C 转接头', '多功能 USB-C 扩展坞', 599.00, 120, 'https://via.placeholder.com/300x200', 2, 1, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP);

SELECT setval(pg_get_serial_sequence('product', 'id'), (SELECT COALESCE(MAX(id), 1) FROM product), true);
