# 青屿商城（HEAN MALL）

Spring Boot 4.2.1 + Java 25 + MyBatis + PostgreSQL + Flyway + 原生 HTML/Bootstrap 的单体电商演示项目。

## 已实现

- 用户注册、登录、退出，Session 认证；BCrypt 密码哈希和用户信息脱敏。
- 商品浏览、详情、SKU 多规格选择与 SKU 加购；首页关键词搜索、分类筛选、价格区间筛选、多维排序与分页。
- 管理端商品管理页：商品搜索/分页、新建、编辑、删除/下架，以及为无 SKU 商品配置规格并生成 SKU、维护现有 SKU 价格库存。
- 用户地址簿：新增、编辑、删除、设默认；结算页可从地址簿选择地址或直接新增，订单仍快照保存当次收货信息。
- 商品评价：已完成订单的买家可对订单明细逐条评分（1-5 星）并填写文字评价，每条明细仅可评价一次；商品详情公开展示平均分、评价总数与分页列表；管理员可在评价管理页回复、修改或清除商家回复，回复随评价公开展示。
- 管理端经营概览（工作台）：实时汇总注册用户、商品上下架与低库存预警、订单状态分布与最近订单，并展示待发货订单、待审批退款、待商家收货、待处理工单、异常支付单与待回复评价等运营待办。
- 收藏夹：商品详情一键收藏/取消收藏，收藏夹分页展示商品价格、库存与上下架状态；重复收藏与取消均幂等。
- 物流轨迹：已发货/已完成订单可查看物流公司、运单号与本地演示时间线（已揽收 → 运输中 → 派送中 → 已签收），买家仅能查看自己的订单，管理员可查看全部。
- 平台介入：买家可在售后待审批、被拒绝或退货流程中申请平台介入并填写原因；售后工作台展示介入标记与原因，便于线下跟进。
- 换货/维修工单：已发货或已完成订单的买家可按订单明细申请换货或维修（不涉及资金），支持取消与平台介入；管理员可同意、拒绝或标记完成，同一明细同时仅允许一个处理中工单。
- 购物车加购、数量修改、删除、清空、批量操作、失效清理、规格切换与勾选结算汇总。
- 从购物车创建订单，服务端读取商品/SKU 价格并计算总额，原子扣减库存。
- 订单分页与状态筛选、改收货信息、再次购买、终态订单软删除、待支付超时关单。
- 订单及订单项查询、幂等创建、归属校验、支付倒计时、支付单与优惠明细展示。
- 待支付、已支付、已发货、已完成、已取消、已退款状态流转；取消待支付订单回补库存。
- 物流发货：管理员填写物流公司/运单号，记录发货与完成时间。
- 优惠券：领券中心、我的优惠券（按未使用/已锁定/已使用/已过期筛选）、领取、结算试算与抵扣、下单锁券、支付核销、取消/退款退券；管理端模板创建与启停。
- 支付单、支付宝/微信/抖音 H5 支付接入、异步回调验签、服务端主动查单兜底、回调审计日志。
- 退款单：支持按金额多次部分退款；买家申请、管理员审批/拒绝/查单、买家撤回；累计退满后回补库存。
- 原生 HTML/Bootstrap 前端：商品搜索/分类/价格区间与排序、商品详情/SKU 选择与评价展示、收藏夹、地址簿、领券中心与我的优惠券、结算选券、订单分页与操作、经营概览工作台、商品/分类/评价/优惠券管理。
- 前端依赖（Bootstrap 5.3、Axios）、青屿商城品牌资源与演示商品插画全部本地化，离线或受限网络下仍可正常展示。
- PostgreSQL 持久化与 Flyway 版本化迁移。
- 统一 API 响应和错误码。

## 支付说明

- 订单进入"已支付"只能由支付回调或服务端查单结果驱动；客户端不能通过状态接口直接支付（`action=PAY` 已移除）。
- 支付渠道由 `app.payment.provider` 决定：
  - `auto`（默认）：启用所有凭证完整的真实渠道（支付宝、微信、抖音），均未配置时回退本地模拟网关；
  - `alipay` / `wechat` / `douyin`：显式启用单个或多个渠道（逗号分隔），凭证缺失时启动失败；
  - `mock`：强制本地模拟网关。
- 生产环境（`SPRING_PROFILES_ACTIVE` 含 `prod` 或 `production`）下 `auto` 找不到任何真实渠道时启动失败，不会静默启用模拟网关；本地演示必须显式设置 `APP_PAYMENT_PROVIDER=mock`。
- 同一订单已由一笔支付单成功后，另一笔晚到的成功通知会把该支付单标记为"异常待处理"并保存渠道流水号，供人工核对退款，不会重复推进订单。
- 微信/抖音 H5 回跳不带可信签名，系统只取本地支付单号并主动查单，回跳参数不参与金额或状态判断。
- 本地模拟网关仅用于演示，不会产生真实扣款；它使用与支付宝相同的签名算法，回调由同一套验签逻辑校验。

## 退款说明

- 支持**按明细数量或按金额、可多次的部分退款**：买家对已支付/已发货/已完成订单申请售后，管理员逐笔审批；同一支付单同时只能有一笔状态为 0/1/6/7 的在途售后。
- 金额模式剩余可退金额 = 支付金额 − 待审批/退款中/待退货/待收货/退款成功退款单金额之和；已拒绝、失败、撤回的单据释放额度。申请时锁定支付单并复核累计金额，防止并发超额。明细模式还会预留并展示在途数量和金额，不能重复选择。
- 退款单状态：0 待审批、1 退款中、2 退款成功、3 退款失败、4 已拒绝、5 已撤回、6 待买家退货、7 待商家收货。
- 每笔审批通过后按该笔金额调用支付宝 `alipay.trade.refund`，`out_request_no` 为退款单号；管理员可对"退款中"单据调用退款查询（`alipay.trade.fastpay.refund.query`）补偿核对。
- **金额兼容模式**：部分退款成功时订单和支付单保持原状态、不回补库存；累计成功退款达到支付金额后，才置为"已退款"并按订单明细一次性回补库存。已取消订单不重复回补。明细模式按上文“按退货结果回补”的规则执行。
- 存在待审批/退款中退款单时，发货、确认收货等操作返回 409；部分退款成功后恢复可操作。
- 支付宝退款同步响应只有 `fund_change=Y` 才认定成功；`fund_change=N`/缺失、`SYSTEM_ERROR` 或网络异常均保持"退款中"并继续占用额度，不能换单号重复申请，需管理员查单确认。只有渠道明确拒绝时才置失败并释放额度。
- 退款失败、拒绝或撤回后可以重新申请；累计退满后不可再申请。
- 退款支持两种不可混用的模式：旧客户端只传 `amount` 时进入金额兼容模式；新页面按 `items:[{orderItemId,quantity}]` 申请明细退款。历史金额退款订单不反推明细，仍保持原整单库存/返券语义。
- 明细退款金额由服务端按订单净价和剩余数量计算；新订单优惠券按明细分摊。已支付未发货仅退款、退货退款确认收货并成功后按数量回补库存；已发货/已完成仅退款不回补。部分退款不退券，整单退完才返还优惠券。已完成订单默认只有确认收货后 7 天内可申请，历史 `complete_time` 为空的订单不拦截。
- 退货退款状态为 `0 待审批 → 6 待买家退货 → 7 待商家收货 → 1 退款中 → 2 成功`；退货地址是可配置的本地演示快照，尚未接真实退货仓。
- 正向订单物流轨迹为本地演示时间线：按发货时间生成揽收、运输、派送节点，订单完成后补充签收节点，不调用真实快递接口。
- 买家可在售后状态 0/4/6/7 申请平台介入，每笔售后仅可申请一次；平台介入为线下处理标记，不改变退款状态与资金流程。
- 已取消订单若收到支付成功回调，支付单会被标记为"异常待处理"并记录渠道交易号，需人工在渠道侧退款。

## 环境要求

- JDK 25+（LTS，编译目标 `release 25`；容器构建与运行镜像使用 Eclipse Temurin 25）
- Maven 3.6+
- PostgreSQL 12+（当前在 Docker `postgres:16` 上验证）
- Redis 8.12.2（共享 Session、商品缓存、布隆过滤器与登录限流）
- RabbitMQ 4.4.2（订单超时延迟消息、死信重试与异步解耦；Broker 不可用时自动降级为数据库扫描）

启动 RabbitMQ（示例，管理台 `http://localhost:15672`）：

```powershell
docker run -d --name ecommerce-rabbitmq `
  -p 5672:5672 -p 15672:15672 `
  -e RABBITMQ_DEFAULT_USER=ecommerce `
  -e RABBITMQ_DEFAULT_PASS=<你的本地RabbitMQ口令> `
  -v ecommerce-rabbitmq-data:/var/lib/rabbitmq `
  rabbitmq:4.4.2-management-alpine
```

启动 Redis（示例）：

```powershell
docker run -d --name ecommerce-redis `
  -p 6379:6379 `
  -v ecommerce-redis-data:/data `
  redis:8.12.2-alpine redis-server --appendonly yes --requirepass <你的本地Redis口令>
```

启动数据库容器（示例）：

```powershell
docker run -d --name ecommerce-pg `
  -e POSTGRES_USER=ecommerce `
  -e POSTGRES_PASSWORD=<你的本地口令> `
  -e POSTGRES_DB=ecommerce `
  -e TZ=Asia/Shanghai `
  -p 5432:5432 `
  -v ecommerce-pg-data:/var/lib/postgresql/data `
  postgres:16
```

自动化测试使用独立库 `ecommerce_test`，需要先创建：

```powershell
docker exec -e PGPASSWORD=<你的本地口令> ecommerce-pg psql -U ecommerce -d postgres -c "CREATE DATABASE ecommerce_test;"
```

## 启动

数据库口令必须通过环境变量提供，不写入仓库：

```powershell
cd "F:\Agent\TRAE CN\workspace\e_business"
$env:DB_PASSWORD = "<你的本地口令>"
$env:REDIS_PASSWORD = "<你的本地Redis口令>"
mvn spring-boot:run
```

或先打包再运行：

```powershell
mvn clean package
$env:DB_PASSWORD = "<你的本地口令>"
$env:REDIS_PASSWORD = "<你的本地Redis口令>"
java -jar target\e-commerce-1.0-SNAPSHOT.jar
```

本地 Redis 未设置口令时不要设置 `REDIS_PASSWORD`（留空即可）。共享 Session 依赖 Redis，Redis 不可用时登录态接口会失败；商品读取与登录限流会自动降级。

本地未启动 RabbitMQ 时，可设置 `$env:APP_MQ_ENABLED = "false"` 关闭消息队列（订单超时仅依赖数据库扫描）；即使不关闭，应用也能正常启动，下单发送失败会自动退避并由数据库扫描兜底。

访问：

- 首页：<http://localhost:8080/ecommerce/index.html>
- 登录：<http://localhost:8080/ecommerce/login.html>
- 订单：<http://localhost:8080/ecommerce/order.html>

常用环境变量：

| 变量 | 默认值 | 说明 |
|---|---|---|
| `DB_HOST` / `DB_PORT` / `DB_NAME` | `localhost` / `5432` / `ecommerce` | 数据库地址 |
| `DB_USER` / `DB_PASSWORD` | `ecommerce` / 无（必填） | 数据库账号口令 |
| `DB_POOL_MAX_SIZE` / `DB_POOL_MIN_IDLE` | `20` / `5` | HikariCP 连接池上限与最小空闲连接（按实例内存与数据库 `max_connections` 调整） |
| `DB_POOL_CONNECTION_TIMEOUT_MS` / `DB_POOL_IDLE_TIMEOUT_MS` / `DB_POOL_MAX_LIFETIME_MS` | `3000` / `600000` / `1800000` | 获取连接超时、空闲回收与连接最大存活时间 |
| `SERVER_PORT` | `8080` | 服务端口 |
| `APP_PAYMENT_PROVIDER` | `auto` | `auto` 启用凭证完整的真实渠道；也可设为 `alipay`、`wechat`、`douyin`、`mock` 或逗号分隔列表。显式列出的渠道缺凭证会启动失败 |
| `APP_PAYMENT_DEFAULT_PROVIDER` | 空 | 默认渠道；`auto` 下优先支付宝，否则取第一个已启用渠道 |
| `APP_PAYMENT_NOTIFY_URL` / `APP_PAYMENT_RETURN_URL` | 空（按当前请求推导） | 全局回调地址；微信/抖音生产应分别配置公网 HTTPS 地址，也可用 `WECHAT_NOTIFY_URL`、`DOUYIN_NOTIFY_URL` 覆盖 |
| `APP_PAYMENT_EXPIRE_MINUTES` | `30` | 支付单有效期 |
| `APP_ORDER_TIMEOUT_MINUTES` | `30` | 订单支付时限；超时后自动取消并释放库存，支付单有效期不会晚于该截止时间 |
| `APP_ORDER_TIMEOUT_SCAN_INTERVAL_MS` | `60000` | 超时关单扫描间隔（毫秒） |
| `APP_AFTER_SALE_COMPLETED_DAYS` | `7` | 已完成订单确认收货后的可申请天数；历史空完成时间不拦截 |
| `APP_AFTER_SALE_RETURN_RECIPIENT` / `APP_AFTER_SALE_RETURN_PHONE` / `APP_AFTER_SALE_RETURN_ADDRESS` | 本地演示值 | 同意退货时写入售后单的退货地址快照，生产应替换为真实退货仓配置 |
| `ALIPAY_GATEWAY` | 沙箱网关 | 支付宝网关地址 |
| `ALIPAY_APP_ID` / `ALIPAY_PRIVATE_KEY` / `ALIPAY_PUBLIC_KEY` | 空 | 支付宝凭证；也可用 `*_PATH` 指向仓库外的密钥文件 |
| `APP_DEMO_ADMIN_ENABLED` / `APP_DEMO_ADMIN_PASSWORD` | `true` / 无（创建管理员时必填） | 本地演示管理员 |
| `APP_CSRF_ENABLED` | `true` | 是否校验 CSRF Token；仅隔离测试可关闭，生产必须开启 |
| `APP_LOGIN_MAX_FAILURES` / `APP_LOGIN_WINDOW_MINUTES` | `5` / `10` | 同一用户名+来源 IP 的失败锁定阈值与窗口（Redis 共享计数，故障回退本地内存） |
| `APP_COOKIE_SECURE` | `false` | 生产 HTTPS 下设为 `true`，仅通过 HTTPS 发送 Session Cookie |
| `REDIS_HOST` / `REDIS_PORT` / `REDIS_DATABASE` | `localhost` / `6379` / `0` | Redis 8.12.2 连接地址 |
| `REDIS_PASSWORD` | 空 | Redis 口令；生产必须设置强口令 |
| `APP_REDIS_ENABLED` | `true` | 缓存/布隆过滤器/登录限流的 Redis 开关；设为 `false` 时回退数据库与本地内存（共享 Session 仍依赖 Redis） |
| `APP_REDIS_PRODUCT_DETAIL_TTL_SECONDS` / `APP_REDIS_PRODUCT_SKU_TTL_SECONDS` / `APP_REDIS_CATEGORY_ACTIVE_TTL_SECONDS` | `600` / `600` / `1800` | 商品详情、SKU 视图、启用分类列表缓存基础 TTL（叠加 ±15% 随机抖动） |
| `APP_REDIS_NULL_TTL_SECONDS` | `30` | 空结果短缓存 TTL，防止缓存穿透 |
| `APP_REDIS_BLOOM_EXPECTED_INSERTIONS` / `APP_REDIS_BLOOM_FALSE_POSITIVE_RATE` | `200000` / `0.01` | 商品 ID 布隆过滤器容量与误判率 |
| `APP_REDIS_CIRCUIT_OPEN_MILLIS` | `5000` | Redis 故障熔断降级时长 |
| `RABBITMQ_HOST` / `RABBITMQ_PORT` / `RABBITMQ_VHOST` | `localhost` / `5672` / `/` | RabbitMQ 4.4.2 连接地址与虚拟主机 |
| `RABBITMQ_USER` / `RABBITMQ_PASSWORD` | `guest` / `guest` | RabbitMQ 账号；生产必须改为强口令 |
| `APP_MQ_ENABLED` | `true` | 消息队列总开关；关闭后不监听、不发送，订单超时仅依赖数据库扫描 |
| `APP_MQ_PUBLISH_BACKOFF_MILLIS` | `10000` | 发送失败后的退避时长，期间跳过发送避免阻塞下单 |
| `APP_MQ_TIMEOUT_BUFFER_MILLIS` | `2000` | 延迟消息相对订单超时的额外缓冲，确保消费时订单已过期 |
| `APP_REPLICAS` | `2` | Compose 中应用副本数；Nginx 1.30.9 通过 Docker DNS 动态发现，默认 2 副本实现应用层高可用 |

## 安全基线

- 所有 POST/PUT/DELETE/PATCH `/api/**` 请求（含登录、注册、退款）都必须携带 Session 级 CSRF Token：请求头 `X-CSRF-TOKEN` 或表单参数 `_csrf`。前端会自动通过 `GET /api/user/csrf-token` 获取并在失效后重试。
- 支付异步通知 `/api/payment/notify` 不使用 CSRF，但必须通过支付宝签名、AppID、金额和状态校验。
- 登录成功后旧 Session 失效并轮换 CSRF Token；Session Cookie 设置 HttpOnly、SameSite=Lax，生产 HTTPS 环境必须设置 `APP_COOKIE_SECURE=true`。
- 登录按"用户名 + 来源 IP"进行失败计数：Redis 可用时通过 Lua 脚本原子计数并多实例共享，默认 5 次失败后锁定 10 分钟，成功登录清零；Redis 故障时熔断并回退单机内存计数。
- 已设置 `Content-Security-Policy`、`X-Frame-Options: DENY`、`X-Content-Type-Options: nosniff`、`Referrer-Policy`、`Permissions-Policy`；错误响应不返回堆栈、SQL 或绑定详情。
- 生产部署应由 Nginx/网关终止 HTTPS，并限制只允许代理访问应用端口；当前登录限流不信任 `X-Forwarded-For`，经代理后 `remoteAddr` 为代理地址，按真实客户端 IP 的限流由 Nginx 网关层承担。

## 缓存与共享会话（Redis 8.12.2）

- **共享 Session**：Spring Session Redis 存储，命名空间 `ecommerce:session`；同一登录态可在多个应用实例间共享，退出登录或改密会立即在所有实例失效。Cookie 名 `SESSION`，路径与上下文 `/ecommerce` 一致。
- **读缓存范围**：商品详情 `product:detail:{id}`、SKU 视图 `product:skus:{id}`、启用分类列表 `category:active`。Redis 只做读加速，唯一业务真相始终是 PostgreSQL；商品/SKU/分类维护、下单扣库存、取消/超时关单、退款回补库存都会在事务提交后失效对应缓存。
- **防缓存穿透**：商品 ID 布隆过滤器（Redis Bitmap，启动时全量预热，新增商品即时写入）+ 不存在 ID 的空结果短 TTL 缓存（默认 30 秒）。布隆过滤器判定不存在时直接返回 404，不查库也不写缓存。
- **防缓存击穿**：热点 Key 未命中时通过 Redis `SET NX` 互斥锁只允许一个请求回源重建，其他请求短暂等待缓存回填，避免并发打满数据库。
- **防缓存雪崩**：分级 TTL（详情/SKU 10 分钟、分类 30 分钟、空结果 30 秒）叠加 ±15% 随机抖动。
- **熔断降级**：Redis 连接/命令失败后短时熔断（默认 5 秒），熔断期间商品读取/分类列表直接回源 PostgreSQL、登录限流回退本地内存计数，应用不因缓存故障整体不可用；Session 属于登录态强依赖，Redis 不可用时登录与需登录接口会失败（生产需保证 Redis 持久化与可用性）。

## 数据库与迁移

- 迁移脚本位于 `src/main/resources/db/migration/`：`V1__init_schema.sql`（用户、商品、订单、订单项、购物车、支付单、回调审计表）、`V2__seed_products.sql`（8 条演示商品并修正序列）、`V3__refund.sql`（退款单）、`V4__partial_refund.sql`（允许多笔成功退款，仅限制一笔在途）、`V5__order_timeout_index.sql`（超时关单扫描索引）、`V6__payment_ops.sql`（异常支付单人工处理字段与对账索引）、`V7__sku_and_coupon.sql`（商品规格、SKU、优惠券模板/用户券/范围/事件表）、`V8__order_shipping_and_soft_delete.sql`（订单物流、完成时间、软删除与分页索引）、`V9__seed_coupon_templates.sql`（4 张演示优惠券）、`V10__category_and_address.sql`（商品分类与用户地址簿）、`V11__after_sale_refund.sql`（明细优惠分摊/累计退款、订单退款模式、退货字段与 `refund_item`）、`V12__after_sale_evidence_and_audit.sql`（售后凭证与操作审计日志）、`V13__local_product_images.sql` / `V14__demo_product_images.sql`（商品图片本地化）、`V15__product_review.sql`（商品评价）、`V16__product_favorite.sql`（收藏夹）、`V17__refund_platform_intervention.sql`（平台介入）、`V18__after_sale_ticket.sql`（换货/维修工单）、`V19__review_reply.sql`（商家回复）与 `V20__query_indexes_and_search.sql`（`pg_trgm` 模糊检索扩展、商品/订单/退款/支付/评价/购物车查询组合与部分索引）。
- V11 按历史订单明细原价占比一次性回填优惠分摊；无法还原当时的券适用范围，因此仅作为历史数据的最佳近似。已有退款的订单固定为金额兼容模式，不反推明细；历史成功退款单的 `stock_restored` 回填为 `TRUE`，避免迁移后重复回补。
- 已应用的迁移不要修改；当前需要继续变更时新增 `V21__*.sql`。校验和不匹配时测试库可直接重建。
- 旧版 `schema.sql`、`data.sql`、`init.sql` 已由 Flyway 接管并删除。

## 性能优化

- **数据库索引与检索**：V20 引入 `pg_trgm` 与 GIN 索引优化商品/评价关键字模糊搜索；为商品列表排序、未删除订单分页、购物车、退款、支付、评价管理列表补充组合/部分索引。
- **消除 N+1 查询**：订单分页/列表批量加载退款占用、评价与可用支付单；退款列表批量加载订单、支付单、已退/占用金额、明细与买家信息；领券中心批量统计各券已领数量；管理端经营概览将 17 次独立 `COUNT` 合并为 1 次聚合查询。
- **连接池与传输**：HikariCP 连接池默认上限 20/最小空闲 5（可用 `DB_POOL_*` 调整，避免超过 PostgreSQL `max_connections`）；静态图片/第三方库缓存 7 天、`common.css/js` 缓存 1 小时，售后凭证接口强制 `no-store`；前端响应式表格仅处理新增行并缓存表头，避免每次刷新重复扫描全部单元格。
- **网关层**：Nginx 1.30.9 启用 HTTP/2、upstream keepalive 长连接、gzip 与分级超时（见部署章节）。

## 切换到真实支付宝沙箱

1. 在支付宝开放平台沙箱环境获取 AppID、应用私钥和支付宝公钥。
2. 配置环境变量（私钥建议用 `ALIPAY_PRIVATE_KEY_PATH` 指向仓库外文件）：

```powershell
$env:ALIPAY_APP_ID = "<沙箱 AppID>"
$env:ALIPAY_PRIVATE_KEY_PATH = "D:\keys\app_private_key.pem"
$env:ALIPAY_PUBLIC_KEY_PATH = "D:\keys\alipay_public_key.pem"
$env:APP_PAYMENT_NOTIFY_URL = "https://<公网可访问域名>/ecommerce/api/payment/notify"
$env:APP_PAYMENT_RETURN_URL = "https://<公网可访问域名>/ecommerce/api/payment/return"
```

3. `APP_PAYMENT_PROVIDER` 保持 `auto`，启动日志会显示使用支付宝网关。
4. 本地回调不可达时，支付结果由同步跳转 + 服务端 `alipay.trade.query` 查单兜底推进；生产环境应保证异步回调地址公网可达。

## 微信 / 抖音 H5 支付

当前实现为**普通商户直连 + 手机外部浏览器 H5 支付**，不是微信内/抖音内 JSAPI、小程序、APP 或 Native 扫码。支付单创建后永久绑定渠道，查单、异步通知、退款和退款查询均按该渠道路由。同一订单有未过期支付单时不能换渠道；旧客户端不传 `provider` 时使用默认渠道。

### 共同前提

- 已开通对应商户号和 H5 支付产品，AppID 已与商户号绑定。
- 在商户平台配置 H5 支付域名；抖音还要求发起跳转的页面域名与配置一致。
- 支付/退款通知必须是**公网可访问的 HTTPS 地址**，不能携带查询字符串；本地 `localhost` 不能作为渠道异步通知地址。
- 金额在系统内为元，渠道接口转换为整数分；签名、验签、通知时间窗、平台证书/公钥 ID 和 AES-256-GCM 解密均在服务端完成。
- 微信/抖音的 `h5_url` 有效期约 5 分钟。每次进入本站收银台都会重新下单获取链接，因此不要把该链接长期缓存或发给他人。

### 微信支付准备与配置

需要准备：AppID、直连商户号 `mchid`、商户 API 证书序列号、商户私钥、微信支付公钥或平台证书、微信支付公钥 ID 或平台证书序列号、APIv3 密钥（32 字节）。

```powershell
$env:APP_PAYMENT_PROVIDER = "wechat"   # 或 "wechat,alipay,mock"
$env:WECHAT_APP_ID = "<已绑定的 AppID>"
$env:WECHAT_MCH_ID = "<商户号>"
$env:WECHAT_MERCHANT_SERIAL_NO = "<商户 API 证书序列号>"
$env:WECHAT_PRIVATE_KEY_PATH = "F:\keys\wechat\merchant_private_key.pem"
$env:WECHAT_PUBLIC_KEY_PATH = "F:\keys\wechat\wechatpay_public_key.pem"
$env:WECHAT_PUBLIC_KEY_ID = "<微信支付公钥 ID>"  # 使用平台证书时改配 WECHAT_PLATFORM_SERIAL_NO
$env:WECHAT_API_V3_KEY_PATH = "F:\keys\wechat\api_v3_key.txt"
$env:WECHAT_NOTIFY_URL = "https://<公网域名>/ecommerce/api/payment/notify/wechat"
$env:WECHAT_H5_APP_URL = "https://<已配置的 H5 域名>"
```

使用平台证书验签时，将 `WECHAT_PUBLIC_KEY_PATH` 指向平台证书 PEM，并设置 `WECHAT_PLATFORM_SERIAL_NO`。不要把 APIv3 密钥或私钥提交到仓库。

### 抖音支付准备与配置

需要准备：网站应用 AppID、直连商户号、商户 API 证书序列号及私钥、抖音支付平台证书/公钥、平台证书序列号或公钥 ID、接口加密密钥（32 字节）。

```powershell
$env:APP_PAYMENT_PROVIDER = "douyin"   # 或 "douyin,alipay,mock"
$env:DOUYIN_APP_ID = "<已绑定的网站应用 AppID>"
$env:DOUYIN_MCH_ID = "<商户号>"
$env:DOUYIN_MERCHANT_SERIAL_NO = "<商户 API 证书序列号>"
$env:DOUYIN_PLATFORM_SERIAL_NO = "<平台证书序列号或公钥 ID>"
$env:DOUYIN_PRIVATE_KEY_PATH = "F:\keys\douyin\merchant_private_key.pem"
$env:DOUYIN_PUBLIC_KEY_PATH = "F:\keys\douyin\douyinpay_platform_cert.pem"
$env:DOUYIN_ENCRYPT_KEY_PATH = "F:\keys\douyin\encrypt_key.txt"
$env:DOUYIN_NOTIFY_URL = "https://<公网域名>/ecommerce/api/payment/notify/douyin"
$env:DOUYIN_H5_APP_URL = "https://<已配置的 H5 域名>"
```

抖音支付官方说明目前没有独立测试环境，真实联调属于正式环境交易。应使用**1 分钱或最小允许金额**，先确认退款规则和账户余额，再进行支付、部分退款、剩余退款和退款查单；不要把本地协议测试描述成真实付款已通过。

### 通知与查单入口

- 支付宝：`POST /ecommerce/api/payment/notify`（表单）。
- 微信：`POST /ecommerce/api/payment/notify/wechat`（原始 JSON + V3 签名头）。
- 抖音：`POST /ecommerce/api/payment/notify/douyin`（原始 JSON + 抖音签名头）。
- 支付回跳：`GET /ecommerce/api/payment/return`；回跳只触发查单并展示结果，不作为支付成功依据。
- 渠道列表：`GET /ecommerce/api/payment/channels`，只返回渠道标识、显示名称和默认标记。

## 演示管理员

应用启动时若不存在 `admin`，会创建本地管理员：

- 用户名：`admin`
- 密码：由环境变量 `APP_DEMO_ADMIN_PASSWORD` 提供

未设置该变量时不会创建管理员（仅打印警告），仓库中不存在默认口令。可用 `APP_DEMO_ADMIN_ENABLED=false` 关闭创建。公开注册始终创建普通用户，不能通过请求字段指定管理员角色。

## 订单超时关单

- 应用启用 Spring 定时任务，默认每 60 秒扫描一次创建时间超过 `APP_ORDER_TIMEOUT_MINUTES`（默认 30 分钟）的待支付订单。
- 关单在独立事务中执行：先对订单行加锁，再核对待支付状态并取消订单、回补商品库存、关闭未完成支付单，与支付回调保持"订单 -> 支付单"的相同加锁顺序。
- 支付单有效期会被限制为不晚于订单截止时间；超过截止时间后支付入口会拒绝创建或展示新的支付单。
- 若关单与渠道支付成功回调并发，回调会按既有逻辑把无法入账的支付单标记为异常，进入支付运营后台人工处理。
- 扫描间隔可通过 `APP_ORDER_TIMEOUT_SCAN_INTERVAL_MS` 调整；多实例部署时各实例会同时扫描，但行锁与状态条件更新保证同一订单只关闭一次、库存只回补一次。

## 支付运营与对账

管理员登录后可访问 `admin-payment.html`（导航栏"支付运营"），或在 API 中调用：

- `GET /api/admin/payment/list?status=&provider=&keyword=&limit=`：按状态、渠道、支付单号/订单号/渠道流水号查询支付单；
- `GET /api/admin/payment/detail?paymentNo=`：支付单详情与最近 50 条回调审计记录；
- `POST /api/admin/payment/{paymentNo}/review`：把未处理的异常支付单标记为已处理，记录处理人、时间与备注；
- `GET /api/admin/payment/summary?from=yyyy-MM-dd&to=yyyy-MM-dd`：按日汇总成功收款、成功退款、异常单和待处理异常数量；
- `GET /api/admin/payment/export?...`：按当前筛选条件导出 CSV 明细。

异常支付单的典型来源：重复支付、已取消订单收到支付成功回调、金额不一致、订单状态冲突。对账汇总按支付时间与退款完成时间统计，渠道账单仍需以渠道后台为准。

## 售后工作台

管理员登录后可访问 `admin-refund.html`（导航栏“售后工作台”），按状态/类型/关键字筛选售后单，查看金额口径、商品明细、退货信息、凭证与操作时间线，并在页面内完成同意、拒绝、确认收货与渠道状态同步。

- 列表数据来自 `GET /api/refund/list`，管理员响应额外包含 `buyerUsername`；详情同样返回该字段，买家调用时为空。
- 拒绝原因必填，所有操作需二次确认；操作成功后列表、摘要与详情自动刷新，冲突或越权直接展示后端消息。

### 换货 / 维修工单

管理员可通过 `admin-after-sale.html`（导航栏“售后工单”）按状态、类型与关键字分页筛选工单，查看问题描述、处理备注、商品与订单信息，并完成同意、拒绝与标记完成。买家在订单页对已发货/已完成订单的明细申请换货或维修，可取消待处理申请；待处理或被拒绝的工单可申请一次平台介入。工单不改变订单状态，也不触发任何退款资金操作。

## 异步消息与订单超时关单（RabbitMQ 4.4.2）

- **主链路（延迟消息）**：下单事务提交后向 `ecommerce.order.exchange` 发送持久化消息（逐消息 TTL = 订单超时时间 + 2 秒缓冲），经延迟队列 `ecommerce.order.timeout.delay` 到期后由死信交换机 `ecommerce.order.dlx` 路由到消费队列 `ecommerce.order.timeout.queue`；消费者调用幂等的 `closeIfExpired(orderId)` 关单并释放库存/优惠券，实现毫秒级按单超时，不再依赖分钟级轮询。
- **手动 ACK 与幂等**：监听采用 `acknowledge-mode=manual`，业务成功后才 `basicAck`；关单在订单行锁内校验状态与超时时间，重复投递不会重复回补库存或优惠券。
- **重试与死信队列**：消费异常由容器做 3 次指数退避重试（默认 500ms 起、上限 5s、无状态重试），重试耗尽或无法解析的毒消息拒绝后进入死信队列 `ecommerce.order.timeout.dlq` 供人工排查；正常消息不会堆积到死信队列。
- **发布确认与退回**：开启 `publisher-confirm-type=correlated`、`publisher-returns=true`、`template.mandatory=true`，未确认或无法路由的消息记录错误日志；业务交换机、死信交换机、队列与绑定均持久化。
- **故障降级**：RabbitMQ 启动慢或不可用时应用照常启动（`missing-queues-fatal=false`、声明异常忽略），下单发送失败只记录限频告警并在退避期内跳过发送，绝不阻断下单；数据库定时扫描任务每 60 秒扫描 `order.timeout-scan-interval-ms` 到期的待支付订单作为最终兜底，多实例通过 Redis 分布式锁互斥，Redis 不可用时退化为本地执行且仍由行锁保证幂等。
- **健康检查策略**：RabbitMQ 是非关键依赖（故障时数据库扫描仍能关单），不纳入 `/actuator/health`，避免 Broker 抖动导致整个应用被摘流或重启。

## 生产部署（Nginx 1.30.9 七层 + LVS/IPVS+Keepalived 四层）

推荐接入拓扑（高可用、无单点）：

```text
客户端 -> 域名解析到 VIP
          -> LVS Director 主/备（IPVS DR 模式四层转发 + Keepalived VRRP 漂移 VIP）
            -> Nginx 1.30.9 Real Server x2（TLS 终止、限流、gzip、动态上游）
              -> Spring Boot 应用实例 x2（无状态；Session/缓存/限流共享 Redis）
                -> PostgreSQL 16（业务真相） / Redis 8.12.2（AOF + volatile-lru） / RabbitMQ 4.4.2（延迟关单 + 死信）
```

### 1. 单机/单域 Docker Compose 编排

仓库提供 [Dockerfile](Dockerfile)、[docker-compose.yml](docker-compose.yml)、[.env.example](.env.example)、[Nginx 1.30.9 配置](deploy/nginx/conf.d/ecommerce.conf) 与 [LVS 配置/脚本](deploy/lvs/)：

1. 复制 `.env.example` 为 `.env`，填写 `DB_PASSWORD`、`REDIS_PASSWORD`、`RABBITMQ_PASSWORD`、`APP_PAYMENT_PROVIDER` 和对应渠道凭证；生产禁止使用 `mock`。
2. 将支付私钥/公钥/APIv3 密钥放到 `secrets/`（已 gitignore），在 `.env` 中使用 `*_PATH=/run/secrets/...`。
3. 将 TLS 证书放到 `deploy/nginx/certs/fullchain.pem` 与 `privkey.pem`，按需修改 Nginx `server_name`。
4. 执行 `docker compose up -d --build`。Compose 编排 Nginx 1.30.9、应用（`APP_REPLICAS` 默认 2 副本）、PostgreSQL 16、Redis 8.12.2（AOF 持久化 + volatile-lru）、RabbitMQ 4.4.2（管理台未暴露到公网）；应用仅在 Compose 内网暴露 8080，公网只经 Nginx 的 80/443 访问。Nginx 使用 `resolver 127.0.0.11` + `upstream ... resolve` 动态感知应用副本扩缩容。
5. 首次部署可临时设置 `APP_DEMO_ADMIN_ENABLED=true` 与 `APP_DEMO_ADMIN_PASSWORD` 创建管理员，完成后改回 `false` 并重启。
6. 健康检查：Nginx 入口 `GET http://<host>/healthz`（固定 200），上游 `GET /ecommerce/actuator/health`（仅暴露 health，不返回配置细节，Redis/RabbitMQ 故障策略见上文），Docker 与 Nginx 已配置探活。

Nginx 1.30.9 网关能力（配置见 [ecommerce.conf](deploy/nginx/conf.d/ecommerce.conf)）：

- **TLS 与跳转**：80 仅保留 `/healthz` 与 ACME 校验，其余 301 到 HTTPS；TLS 1.2/1.3；HSTS、`X-Content-Type-Options`、`Referrer-Policy`；隐藏文件 403。
- **限流与连接保护**：登录接口按真实客户端 IP 限流 `10r/m`（burst=10，超限 429，与应用内 Redis 用户名+IP 原子锁定互补）；通用 API `30r/s`（burst=60）；单 IP 并发连接 50。
- **性能与稳定性**：`least_conn` 负载均衡 + upstream keepalive 长连接（32 连接）；JSON/文本 gzip；`client_max_body_size 8m`（覆盖售后凭证 5MB/请求 6MB，避免被网关 413 误拦截）；代理连接 5s、读写 60s；`proxy_next_upstream error timeout` 仅对安全场景重试下一台，避免重复提交订单。
- **真实客户端 IP**：Nginx 层限流直接使用 `$remote_addr`（LVS DR 模式下即客户端真实 IP），并向后端传递 `X-Real-IP`/`X-Forwarded-For`/`X-Forwarded-Proto`；应用 `remoteAddr` 限流不信任转发头，按真实 IP 的限流由 Nginx 承担。

### 2. 多机接入：LVS（IPVS + Keepalived 2.3.x）四层高可用

多机生产环境在 Nginx Real Server 前增加两台 LVS Director，使用 DR 直接路由模式（响应由 Nginx 直接回客户端，Director 只做四层分发），Keepalived VRRP 保证 VIP 主备漂移：

1. **两台 Nginx Real Server**（监听 0.0.0.0:80/443）：分别执行 `sudo ./deploy/lvs/setup-lvs-realserver.sh <VIP> 32`，脚本会关闭 ARP 应答/宣告（`arp_ignore=1`、`arp_announce=2`）、把 VIP 绑定到 `lo` 并注册 systemd 开机自启、放行防火墙 80/443。Nginx 配置只需把 `upstream` 改为实际应用节点 IP/内网 DNS（裸机环境同时调整 `resolver`）。
2. **两台 LVS Director**：复制 [lvs.env.example](deploy/lvs/lvs.env.example) 为 `/etc/lvs/lvs.env`，分别设置 `LVS_ROLE=master/backup`、各自 `LVS_LOCAL_IP` 与对端 `LVS_PEER_IP`、`LVS_VIP`、`LVS_AUTH_PASS`（最长 8 位且两端一致）、`NGINX_REAL_IPS`；执行 `sudo ./deploy/lvs/setup-lvs-director.sh /etc/lvs/lvs.env`。脚本安装 `keepalived`/`ipvsadm`，渲染 [keepalived.conf.template](deploy/lvs/keepalived.conf.template)（VRRP 单播 + `virtual_server` 80/443 DR 模式 + `wrr` + 每台 Nginx 的 TCP_CHECK 健康检查），开启 `ip_forward`/关闭 ICMP 重定向，`keepalived -t` 校验通过后启动。可用 `RENDER_ONLY=1 LVS_OUTPUT=/tmp/keepalived.conf` 仅生成配置审阅。
3. **验证**：Director 上 `ipvsadm -Ln` 应看到 VIP 80/443 后端列表；主节点停止 keepalived 后 VIP 漂移到备节点、业务不中断；Nginx 节点可继续用 `/healthz` 做 L7 探活。
4. **防火墙/安全组**：放行客户端到 VIP 的 TCP 80/443；Director 与 Real Server 内网互通；VRRP 使用单播（模板已配置 `unicast_src_ip`/`unicast_peer`）无需额外放行组播，如改用组播需放行协议 112。

## 测试

```powershell
$env:DB_PASSWORD = "<你的本地口令>"
mvn test
```

测试使用真实 PostgreSQL 的独立库 `ecommerce_test`（需容器已启动、测试库已创建）；基线测试不依赖外部 Redis 与 RabbitMQ（关闭 Redis 缓存/限流并排除 Redis Session 自动配置、关闭消息队列）。当前全量 196 项测试（另有 6 项真实 Redis 与 3 项真实 RabbitMQ 4.4.2 集成用例默认跳过：本地 Redis 监听 16379 后设置 `REDIS_TEST_ENABLED=true`；本地 RabbitMQ 监听 5672、账号 `ecommerce/ecommerce_rabbit_2026` 后设置 `RABBIT_TEST_ENABLED=true`），覆盖：

- 未登录、普通用户和管理员的接口授权；
- BCrypt、用户响应脱敏、重复用户名，以及当前用户资料更新、原密码校验、改密后会话失效；
- 购物车归属与数量校验；
- 服务端计价、库存不足、订单幂等与越权访问；
- 订单项写入异常时事务回滚；
- 并发库存条件更新、并发同幂等键下单；
- 订单状态机与取消回补；
- 支付单创建与幂等、金额取自订单、越权支付与查单；
- 回调验签失败拒绝、金额不符拒绝、重复回调幂等、已取消订单收到回调、并发回调只产生一笔成功支付；
- 主动查单兜底、买家不能再通过状态接口支付；
- 支付渠道自动选择、多渠道幂等/冲突与凭证缺失时启动失败；
- 微信/抖音 H5 下单、查单、退款、退款查询的本地签名 HTTP 契约测试；
- 微信/抖音通知验签解密、渠道身份/金额校验及多渠道部分退款闭环；
- 订单超时关单、库存回补幂等、已支付订单不被误关、支付单有效期封顶；
- 支付运营权限、异常单筛选/人工处理、回调审计与对账汇总、CSV 导出；
- 订单分页/状态与用户筛选、改收货信息、再次购买、软删除、倒计时、物流发货与确认收货；
- 优惠券领取/试算/下单抵扣/核销/退款退券，以及管理端全场/指定商品/指定类目券创建、目标校验、范围名称回显、启停与领券中心；
- 商品分类 CRUD/引用保护、商品分页搜索/状态筛选、C 端价格区间筛选与排序（默认/最新/价格升降序）及参数校验、管理端为无 SKU 商品生成 SKU、SKU 更新与汇总回写；
- 地址簿新增/编辑/删除/默认地址切换、归属校验与默认地址自动补位；
- 商品评价：完成订单逐条评价、重复评价冲突、未完成/越权/全额退款拦截、公开列表平均分与分页；管理端评价列表权限、按状态/商品/关键字筛选分页、隐藏与恢复展示及公开评分联动；商家回复权限、新增/修改/清除、300 字长度校验与商品详情公开回显；
- 管理端经营概览：仅管理员可访问，聚合用户、商品上下架与低库存、订单状态分布、最近订单、退款/工单/异常支付/评价待办统计；
- 收藏夹：收藏/取消幂等、状态查询、分页列表、用户隔离与下架商品拦截；
- 物流轨迹：发货可见、完成签收、归属校验、未发货拦截与管理员查看；
- 平台介入：状态限制、归属校验、原因校验、重复申请冲突与管理员可见；
- 售后工单：申请归属/订单状态/数量校验、同一明细唯一在途、取消与再次申请、管理员同意/拒绝/完成、平台介入一次性与分页筛选；
- 明细退款试算/超数量/跨订单/模式冲突、7 天售后窗口、退货物流与确认收货、部分退款尾差、整单返券、库存回补与重复通知幂等；
- 售后凭证上传/列表/删除、鉴权读取（本人或管理员，未登录 401、非本人 404）、旧公开静态路径 404、状态限制与文件清理，售后时间线覆盖申请/拒绝/审批/退货/收货/渠道结果及操作人；
- 管理员售后工作台：买家用户名可见性、买家数据隔离、页面/导航/操作契约、筛选分页与审批收货同步操作；
- 前端页面冒烟：商品搜索/分类/价格区间/排序/分页、商品详情/SKU、地址簿与结算选地址、管理端经营概览、商品/SKU 配置与分类维护、结算选券、订单分页/倒计时/改地址/再次购买/物流/明细售后与退货操作（含订单接口直接返回退款截止时间）、售后凭证与进度入口、购物车规格展示/切换规格/批量删除/清理失效/清空、登录后安全回跳原页面、领券中心与我的优惠券、管理端评价管理（含商家回复）与券管理契约标记；
- 统一异常与静态资源：不存在路径 JSON 404、方法不支持 405、内容类型不支持 415，静态资源 `Cache-Control` 缓存头与凭证接口 `no-store`；
- Redis 降级：Redis 不可达时应用启动、商品/分类/SKU 读取回源 PostgreSQL 且数据不陈旧、登录限流回退本地内存；真实 Redis 8.12.2 用例覆盖商品/分类缓存与提交后失效、布隆过滤器拦截不存在 ID、空结果短缓存、热点 Key 互斥重建、Lua 原子限流（含登录接口 429）；
- RabbitMQ 降级与真实 Broker：RabbitMQ 不可达时应用启动、发送失败不抛异常且退避跳过、数据库扫描兜底仍可用；真实 RabbitMQ 4.4.2 用例覆盖拓扑声明、持久化延迟消息 TTL、TTL+DLX 路由消费关单与幂等重投、毒消息进入死信队列。

微信/抖音测试使用临时 RSA 密钥、本地假 HTTP 网关和测试通知，不访问真实商户接口。由于当前没有商户资料，**尚未进行真实微信/抖音付款、退款或公网回调验证**。

测试报告位于 `target/surefire-reports/`；最近一次全量回归报告见 [测试报告-全量回归-2026-12-08.md](测试报告-全量回归-2026-12-08.md)。

## 主要 API

所有响应结构为：

```json
{
  "code": "OK",
  "message": "success",
  "data": {}
}
```

HTTP 状态码：400 参数错误、401 未登录、403 无权限、404 资源不存在或不可见、405 方法不支持、409 业务状态冲突、415 内容类型不支持。

| 方法 | 路径 | 说明 |
|---|---|---|
| POST | `/api/user/register` | 注册 |
| POST | `/api/user/login` | 登录 |
| POST | `/api/user/logout` | 退出 |
| GET | `/api/user/info` | 当前用户 |
| PUT | `/api/user/profile` | 当前用户更新邮箱、电话、地址；不可修改用户名、角色或密码 |
| PUT | `/api/user/password` | 验证当前密码后修改密码；成功后当前 Session 失效 |
| GET | `/api/user/csrf-token` | 获取当前 Session 的 CSRF Token |
| GET | `/api/user/address/list` | 当前用户地址簿 |
| POST | `/api/user/address/add` | 新增地址；第一条自动设为默认 |
| PUT | `/api/user/address/update/{id}` | 编辑地址；仅本人 |
| DELETE | `/api/user/address/delete/{id}` | 删除地址（软删除）；默认地址删除后自动补位 |
| POST | `/api/user/address/default/{id}` | 设为默认地址 |
| GET | `/api/category/list` | 启用中的商品分类（公开） |
| GET | `/api/category/admin/list` | 管理员：全部分类（含各分类商品数） |
| POST/PUT/DELETE | `/api/category/add`、`/update/{id}`、`/delete/{id}` | 管理员：分类维护；分类被商品引用时拒绝删除 |
| GET | `/api/product/list` | 商品列表（旧接口，保持兼容） |
| GET | `/api/product/page?page=&size=&keyword=&categoryId=&minPrice=&maxPrice=&sort=` | C 端商品分页搜索，仅返回上架商品；支持价格闭区间与 `sort`（default/newest/price_asc/price_desc） |
| GET | `/api/product/admin/page?page=&size=&keyword=&categoryId=&status=` | 管理员：商品分页搜索，可按状态筛选 |
| GET | `/api/product/detail/{id}` | 商品详情 |
| GET | `/api/product/{productId}/skus` | 商品规格与 SKU 列表（公开） |
| POST | `/api/product/{productId}/skus/config` | 管理员：为无 SKU 商品配置规格并生成 SKU |
| PUT | `/api/product/{productId}/skus/{skuId}` | 管理员：维护现有 SKU 价格、库存、图片与状态 |
| POST/PUT/DELETE | `/api/product/add`、`/update`、`/delete/{id}` | 管理员商品维护；已配置 SKU 的商品删除会转为下架 |
| GET | `/api/review/product/{productId}?page=&size=` | 商品评价公开分页列表（含平均分与评价总数） |
| POST | `/api/review` | 买家对已完成订单明细提交评价（1-5 星，每条明细仅一次） |
| GET | `/api/admin/review/page?page=&size=&productId=&status=&keyword=` | 管理员：商品评价分页查询 |
| PUT | `/api/admin/review/{id}/status?status=` | 管理员：隐藏（0）或恢复展示（1）评价；隐藏后不计入公开列表与平均分 |
| PUT | `/api/admin/review/{id}/reply` | 管理员：回复/修改/清除商家回复（`replyContent` 最多 300 字符，空字符串清除，回复随评价公开展示） |
| GET | `/api/admin/dashboard` | 管理员：经营概览，返回用户/商品/订单状态统计、低库存商品、最近订单及售后/支付/评价待办数量 |
| GET | `/api/favorite/page?page=&size=` | 当前用户收藏夹分页 |
| GET | `/api/favorite/status/{productId}` | 当前用户是否已收藏该商品 |
| POST | `/api/favorite/{productId}` | 收藏商品（重复收藏幂等） |
| DELETE | `/api/favorite/{productId}` | 取消收藏（重复取消幂等） |
| GET | `/api/logistics/{orderId}` | 订单物流轨迹（买家仅本人，管理员可查全部） |
| POST | `/api/refund/{refundNo}/platform-intervention` | 买家申请平台介入售后
| POST | `/api/after-sale/tickets` | 买家提交换货/维修申请（按订单明细与数量）
| GET | `/api/after-sale/tickets?orderId=` | 买家查看自己的工单，可按订单过滤
| GET | `/api/after-sale/tickets/{ticketNo}` | 工单详情（本人或管理员）
| POST | `/api/after-sale/tickets/{ticketNo}/cancel` | 买家取消待处理工单
| POST | `/api/after-sale/tickets/{ticketNo}/intervene` | 买家申请平台介入（待处理/已拒绝，仅一次）
| GET | `/api/after-sale/tickets/admin?page=&size=&status=&type=&keyword=` | 管理员工单分页
| POST | `/api/after-sale/tickets/{ticketNo}/approve`、`/reject`、`/complete` | 管理员处理工单（0→1/0→2/1→3） |
| GET | `/api/cart/list` | 当前用户购物车 |
| POST | `/api/cart/add?productId=&skuId=&quantity=` | 加购；有 SKU 的商品必须传 `skuId` |
| PUT | `/api/cart/update/quantity?cartId=&quantity=` | 修改数量 |
| DELETE | `/api/cart/delete/{id}` | 删除购物车项 |
| GET | `/api/cart/checkout?cartIds=1,2` | 结算汇总 |
| POST | `/api/order/create` | 从购物车创建订单，可传 `userCouponId` 抵扣 |
| GET | `/api/order/list` | 当前用户订单；管理员可查看全部（旧接口，保持兼容） |
| GET | `/api/order/page?page=&size=&status=&userId=` | 订单分页；普通用户仅看自己，管理员可看全量并按用户筛选 |
| GET | `/api/order/detail/{id}` | 订单及明细、物流、支付单与倒计时 |
| PUT | `/api/order/{id}/address` | 待支付订单修改收货信息 |
| POST | `/api/order/{id}/rebuy` | 将订单商品重新加入购物车 |
| DELETE | `/api/order/{id}` | 删除已取消/已完成/已退款订单（软删除） |
| PUT | `/api/order/{id}/status?action=CANCEL` | 取消（待支付）/ 确认收货（已发货）；管理员发货使用 `SHIP`，并必须传 `shippingCompany`、`shippingNo` |
| GET | `/api/coupon/available` | 领券中心可领取模板（含用户领取状态） |
| GET | `/api/coupon/list?status=` | 我的优惠券；`status` 可选 0 未使用、1 已锁定、2 已使用、3 已过期 |
| POST | `/api/coupon/claim?templateId=` | 领取优惠券 |
| POST | `/api/coupon/trial` | 按购物车项试算可用券与抵扣金额 |
| GET | `/api/admin/coupon/templates?status=` | 管理员：优惠券模板列表 |
| POST | `/api/admin/coupon/templates` | 管理员：创建优惠券；`scopeType=1/2/3` 分别表示全场/指定商品/指定类目，范围券需传 `targetIds` |
| PUT | `/api/admin/coupon/templates/{id}/status?status=` | 管理员：发放/停用/转草稿 |
| POST | `/api/payment/create` | 为待支付订单创建支付单，返回 `paymentNo` 与 `payUrl` |
| GET | `/api/payment/cashier/{paymentNo}` | 收银台页面（支付宝自动提交表单或模拟收银台） |
| GET | `/api/payment/detail?paymentNo=` | 支付单状态 |
| POST | `/api/payment/sync?paymentNo=` | 服务端主动查单兜底 |
| POST | `/api/payment/mock/confirm?paymentNo=` | 仅模拟网关：签名回调并投递 |
| POST | `/api/payment/notify` | 支付宝异步回调（匿名可达，必须验签） |
| GET | `/api/payment/return` | 支付宝同步跳转（验签后查单兜底，再跳转支付结果页） |
| POST | `/api/refund/apply` | 买家申请售后：`items` 明细模式或 `amount` 金额兼容模式；可带 `refundType=1/2` |
| POST | `/api/refund/quote` | 明细退款试算，返回逐项优惠与退款金额，不占用额度 |
| GET | `/api/refund/order/{orderId}/refundable` | 售后资格、退款模式、在途单与明细可退数量/金额 |
| POST | `/api/refund/{refundNo}/return-ship` | 买家为待退货售后单填写物流公司、运单号 |
| POST | `/api/refund/{refundNo}/confirm-receipt` | 管理员确认收到退货并发起渠道退款 |
| POST | `/api/refund/{refundNo}/approve` | 管理员审批：仅退款进入退款中；退货退款进入待买家退货 |
| POST | `/api/refund/{refundNo}/reject` | 管理员拒绝退款申请 |
| POST | `/api/refund/{refundNo}/sync` | 管理员查询渠道退款结果（退款中补偿） |
| POST | `/api/refund/{refundNo}/cancel` | 买家撤回待审批的退款申请 |
| GET | `/api/refund/list` | 退款单列表；管理员可查看全部并返回 `buyerUsername` |
| GET | `/api/refund/detail?refundNo=` | 退款单详情；管理员额外返回买家用户名 |
| GET | `/api/refund/{refundNo}/audit-logs` | 售后操作时间线；买家仅限本人 |
| POST | `/api/refund/{refundNo}/attachments` | 上传凭证（multipart 字段 `file`，仅待审批，最多 5 个，单文件最大 5MB） |
| GET | `/api/refund/{refundNo}/attachments` | 查看凭证列表；`fileUrl` 指向鉴权读取接口 |
| GET | `/api/refund/{refundNo}/attachments/{attachmentId}/file` | 鉴权读取凭证文件（仅买家本人或管理员；`Cache-Control: no-store`，不再暴露公开静态目录） |
| DELETE | `/api/refund/{refundNo}/attachments/{attachmentId}` | 删除凭证并清理本地文件 |
| GET | `/api/admin/payment/list` | 管理员：支付单查询（状态/渠道/关键字） |
| GET | `/api/admin/payment/detail?paymentNo=` | 管理员：支付单详情与回调审计 |
| POST | `/api/admin/payment/{paymentNo}/review` | 管理员：异常支付单人工处理标记 |
| GET | `/api/admin/payment/summary?from=&to=` | 管理员：按日对账汇总 |
| GET | `/api/admin/payment/export?status=&provider=&keyword=` | 管理员：导出 CSV 支付明细 |

创建订单请求示例：

```json
{
  "cartIds": [1, 2],
  "recipientName": "张三",
  "recipientPhone": "13800000000",
  "recipientAddress": "测试地址",
  "idempotencyKey": "本次提交的唯一字符串，16-64 位"
}
```

创建支付单请求示例：

```json
{
  "orderId": 1,
  "idempotencyKey": "本次提交的唯一字符串，16-64 位"
}
```

申请部分退款请求示例：

```json
{
  "orderId": 1,
  "amount": 100.00,
  "reason": "部分商品协商退款"
}
```

订单金额、商品名称和成交单价由服务端根据数据库商品生成，客户端不能指定；支付金额取自订单总额，回调金额只用于比对。退款金额由买家提交，但必须通过服务端剩余可退金额校验。

## 数据说明

- 数据保存在 PostgreSQL，应用重启不会丢失；容器数据卷为 `ecommerce-pg-data`。
- 这是本地学习演示项目，当前已包含优惠券、订单分页、物流单号与轨迹、商品分类/搜索/筛选与排序、商品与 SKU 管理、地址簿、商品评价与评价管理、收藏夹、平台介入、换货/维修工单、按订单明细退款与退货退款流程；仍不支持真实物流接口。
- 用户可在账号设置页维护邮箱、电话和常用地址，也可验证原密码后修改密码；修改成功后需重新登录。管理端目前覆盖经营概览工作台、商品、分类、评价、优惠券、支付运营、售后工作台与售后工单；经营概览实时汇总待办与低库存预警（在售库存 ≤ 10），分类页支持新增、改名、排序、启停和删除，并展示各分类商品数，退款/订单管理复用订单页与退款接口。
- 领券中心页内提供“可领取优惠券”和“我的优惠券”两个页签；我的优惠券按全部/未使用/已锁定/已使用/已过期展示范围、有效期、券号与关联订单，已使用券可直接跳转对应订单。管理端“评价管理”支持按展示状态、关键字筛选评价、回复买家评价并隐藏或恢复展示；商家回复会随评价在商品详情公开展示，可修改或清除，隐藏评价及其回复不会出现在商品详情公开列表和平均分中，但买家仍不可对同一订单明细重复评价。
- 优惠券管理端支持全场券、指定商品券和指定类目券：商品可按名称搜索、多选，类目来自分类管理；列表和领券中心展示具体范围名称，历史目标删除后会提示失效数量，不影响订单明细按商品 ID 分摊的既有规则。
- 微信/抖音/支付宝真实商户付款、退款与公网回调仍需单独验收；演示环境默认使用模拟支付网关，不要用于真实收款。

## 恢复来源

该项目从 Trae 本地文件历史和分享记录恢复，详见 `RECOVERY-NOTES.md` 与 `RECOVERY-MANIFEST.json`。原仓库的 Git 元数据、部署目录和部分历史文件未恢复。
