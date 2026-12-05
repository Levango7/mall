# 电商系统（学习演示版）

Spring Boot 2.7 + MyBatis + PostgreSQL + Flyway + 原生 HTML/Bootstrap 的单体电商演示项目。

## 已实现

- 用户注册、登录、退出，Session 认证；BCrypt 密码哈希和用户信息脱敏。
- 商品浏览、详情；管理员商品新增、修改、删除接口。
- 购物车加购、数量修改、删除、清空、勾选结算汇总。
- 从购物车创建订单，服务端读取商品价格并计算总额，原子扣减库存。
- 订单及订单项查询、幂等创建、归属校验。
- 待支付、已支付、已发货、已完成、已取消、已退款状态流转；取消待支付订单回补库存。
- 支付单、支付宝电脑网站支付接入、异步回调验签、服务端主动查单兜底、回调审计日志。
- 退款单：支持按金额多次部分退款；买家申请、管理员审批/拒绝/查单、买家撤回；累计退满后回补库存。
- PostgreSQL 持久化与 Flyway 版本化迁移。
- 统一 API 响应和错误码。

## 支付说明

- 订单进入"已支付"只能由支付回调或服务端查单结果驱动；客户端不能通过状态接口直接支付（`action=PAY` 已移除）。
- 支付渠道由 `app.payment.provider` 决定：
  - `auto`（默认）：配置了支付宝凭证则使用支付宝，否则使用本地模拟网关；
  - `alipay`：强制支付宝，凭证缺失时启动失败；
  - `mock`：强制本地模拟网关。
- 本地模拟网关仅用于演示，不会产生真实扣款；它使用与支付宝相同的签名算法，回调由同一套验签逻辑校验。

## 退款说明

- 支持**按金额、可多次的部分退款**：买家对已支付/已发货/已完成订单申请退款并填写金额，管理员逐笔审批；同一支付单同时只能有一笔待审批/退款中退款单。
- 剩余可退金额 = 支付金额 − 待审批/退款中/退款成功退款单金额之和；已拒绝、失败、撤回的单据释放额度。申请时锁定支付单并复核累计金额，防止并发超额。
- 退款单状态：0 待审批、1 退款中、2 退款成功、3 退款失败、4 已拒绝、5 已撤回。
- 每笔审批通过后按该笔金额调用支付宝 `alipay.trade.refund`，`out_request_no` 为退款单号；管理员可对"退款中"单据调用退款查询（`alipay.trade.fastpay.refund.query`）补偿核对。
- **部分退款成功时订单和支付单保持原状态，不回补库存**；累计成功退款达到支付金额后，才把支付单/订单置为"已退款"，并按订单明细一次性回补库存。已取消订单不重复回补。
- 存在待审批/退款中退款单时，发货、确认收货等操作返回 409；部分退款成功后恢复可操作。
- 支付宝退款同步响应只有 `fund_change=Y` 才认定成功；`fund_change=N`/缺失、`SYSTEM_ERROR` 或网络异常均保持"退款中"并继续占用额度，不能换单号重复申请，需管理员查单确认。只有渠道明确拒绝时才置失败并释放额度。
- 退款失败、拒绝或撤回后可以重新申请；累计退满后不可再申请。
- 当前不支持按商品明细/数量退款，因此无法把部分退款金额对应到具体商品，也不会逐笔回补库存。
- 已取消订单若收到支付成功回调，支付单会被标记为"异常待处理"并记录渠道交易号，需人工在渠道侧退款。

## 环境要求

- JDK 8+（当前已在 JDK 17 上验证运行）
- Maven 3.6+
- PostgreSQL 12+（当前在 Docker `postgres:16` 上验证）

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
mvn spring-boot:run
```

或先打包再运行：

```powershell
mvn clean package
$env:DB_PASSWORD = "<你的本地口令>"
java -jar target\e-commerce-1.0-SNAPSHOT.jar
```

访问：

- 首页：<http://localhost:8080/ecommerce/index.html>
- 登录：<http://localhost:8080/ecommerce/login.html>
- 订单：<http://localhost:8080/ecommerce/order.html>

常用环境变量：

| 变量 | 默认值 | 说明 |
|---|---|---|
| `DB_HOST` / `DB_PORT` / `DB_NAME` | `localhost` / `5432` / `ecommerce` | 数据库地址 |
| `DB_USER` / `DB_PASSWORD` | `ecommerce` / 无（必填） | 数据库账号口令 |
| `SERVER_PORT` | `8080` | 服务端口 |
| `APP_PAYMENT_PROVIDER` | `auto` | 支付渠道选择 |
| `APP_PAYMENT_NOTIFY_URL` / `APP_PAYMENT_RETURN_URL` | 空（按当前请求推导） | 回调地址；真实沙箱需公网可达 |
| `APP_PAYMENT_EXPIRE_MINUTES` | `30` | 支付单有效期 |
| `ALIPAY_GATEWAY` | 沙箱网关 | 支付宝网关地址 |
| `ALIPAY_APP_ID` / `ALIPAY_PRIVATE_KEY` / `ALIPAY_PUBLIC_KEY` | 空 | 支付宝凭证；也可用 `*_PATH` 指向仓库外的密钥文件 |
| `APP_DEMO_ADMIN_ENABLED` / `APP_DEMO_ADMIN_PASSWORD` | `true` / 无（创建管理员时必填） | 本地演示管理员 |
| `APP_CSRF_ENABLED` | `true` | 是否校验 CSRF Token；仅隔离测试可关闭，生产必须开启 |
| `APP_LOGIN_MAX_FAILURES` / `APP_LOGIN_WINDOW_MINUTES` | `5` / `10` | 同一用户名+来源 IP 的失败锁定阈值与窗口 |
| `APP_COOKIE_SECURE` | `false` | 生产 HTTPS 下设为 `true`，仅通过 HTTPS 发送 Session Cookie |

## 安全基线

- 所有 POST/PUT/DELETE/PATCH `/api/**` 请求（含登录、注册、退款）都必须携带 Session 级 CSRF Token：请求头 `X-CSRF-TOKEN` 或表单参数 `_csrf`。前端会自动通过 `GET /api/user/csrf-token` 获取并在失效后重试。
- 支付异步通知 `/api/payment/notify` 不使用 CSRF，但必须通过支付宝签名、AppID、金额和状态校验。
- 登录成功后旧 Session 失效并轮换 CSRF Token；Session Cookie 设置 HttpOnly、SameSite=Lax，生产 HTTPS 环境必须设置 `APP_COOKIE_SECURE=true`。
- 登录按"用户名 + 来源 IP"进行单机内存失败计数，默认 5 次失败后锁定 10 分钟，成功登录清零；多实例部署应在 Redis/网关层实现共享限流。
- 已设置 `Content-Security-Policy`、`X-Frame-Options: DENY`、`X-Content-Type-Options: nosniff`、`Referrer-Policy`、`Permissions-Policy`；错误响应不返回堆栈、SQL 或绑定详情。
- 生产部署应由 Nginx/网关终止 HTTPS，并限制只允许代理访问应用端口；当前 `remoteAddr` 限流不信任 `X-Forwarded-For`。

## 数据库与迁移

- 迁移脚本位于 `src/main/resources/db/migration/`：`V1__init_schema.sql`（用户、商品、订单、订单项、购物车、支付单、回调审计表）、`V2__seed_products.sql`（8 条演示商品并修正序列）、`V3__refund.sql`（退款单）与 `V4__partial_refund.sql`（允许多笔成功退款，仅限制一笔在途）。
- 已应用的迁移不要修改；需要变更时新增 `V5__*.sql`。校验和不匹配时测试库可直接重建。
- 旧版 `schema.sql`、`data.sql`、`init.sql` 已由 Flyway 接管并删除。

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

## 演示管理员

应用启动时若不存在 `admin`，会创建本地管理员：

- 用户名：`admin`
- 密码：由环境变量 `APP_DEMO_ADMIN_PASSWORD` 提供

未设置该变量时不会创建管理员（仅打印警告），仓库中不存在默认口令。可用 `APP_DEMO_ADMIN_ENABLED=false` 关闭创建。公开注册始终创建普通用户，不能通过请求字段指定管理员角色。

## 测试

```powershell
$env:DB_PASSWORD = "<你的本地口令>"
mvn test
```

测试使用真实 PostgreSQL 的独立库 `ecommerce_test`（需容器已启动、测试库已创建），覆盖：

- 未登录、普通用户和管理员的接口授权；
- BCrypt、用户响应脱敏、重复用户名；
- 购物车归属与数量校验；
- 服务端计价、库存不足、订单幂等与越权访问；
- 订单项写入异常时事务回滚；
- 并发库存条件更新、并发同幂等键下单；
- 订单状态机与取消回补；
- 支付单创建与幂等、金额取自订单、越权支付与查单；
- 回调验签失败拒绝、金额不符拒绝、重复回调幂等、已取消订单收到回调、并发回调只产生一笔成功支付；
- 主动查单兜底、买家不能再通过状态接口支付；
- 支付渠道自动选择与凭证缺失时启动失败。

测试报告位于 `target/surefire-reports/`。

## 主要 API

所有响应结构为：

```json
{
  "code": "OK",
  "message": "success",
  "data": {}
}
```

HTTP 状态码：400 参数错误、401 未登录、403 无权限、404 资源不存在或不可见、409 业务状态冲突。

| 方法 | 路径 | 说明 |
|---|---|---|
| POST | `/api/user/register` | 注册 |
| POST | `/api/user/login` | 登录 |
| POST | `/api/user/logout` | 退出 |
| GET | `/api/user/info` | 当前用户 |
| GET | `/api/user/csrf-token` | 获取当前 Session 的 CSRF Token |
| GET | `/api/product/list` | 商品列表 |
| GET | `/api/product/detail/{id}` | 商品详情 |
| POST/PUT/DELETE | `/api/product/add`、`/update`、`/delete/{id}` | 管理员商品维护 |
| GET | `/api/cart/list` | 当前用户购物车 |
| POST | `/api/cart/add?productId=&quantity=` | 加购 |
| PUT | `/api/cart/update/quantity?cartId=&quantity=` | 修改数量 |
| DELETE | `/api/cart/delete/{id}` | 删除购物车项 |
| GET | `/api/cart/checkout?cartIds=1,2` | 结算汇总 |
| POST | `/api/order/create` | 从购物车创建订单 |
| GET | `/api/order/list` | 当前用户订单；管理员可查看全部 |
| GET | `/api/order/detail/{id}` | 订单及明细 |
| PUT | `/api/order/{id}/status?action=CANCEL` | 取消（待支付）/ 确认收货（已发货）；管理员发货使用 `SHIP` |
| POST | `/api/payment/create` | 为待支付订单创建支付单，返回 `paymentNo` 与 `payUrl` |
| GET | `/api/payment/cashier/{paymentNo}` | 收银台页面（支付宝自动提交表单或模拟收银台） |
| GET | `/api/payment/detail?paymentNo=` | 支付单状态 |
| POST | `/api/payment/sync?paymentNo=` | 服务端主动查单兜底 |
| POST | `/api/payment/mock/confirm?paymentNo=` | 仅模拟网关：签名回调并投递 |
| POST | `/api/payment/notify` | 支付宝异步回调（匿名可达，必须验签） |
| GET | `/api/payment/return` | 支付宝同步跳转（验签后查单兜底，再跳转支付结果页） |
| POST | `/api/refund/apply` | 买家申请退款（含 amount，可多次部分退款） |
| POST | `/api/refund/{refundNo}/approve` | 管理员审批通过并调用渠道退款 |
| POST | `/api/refund/{refundNo}/reject` | 管理员拒绝退款申请 |
| POST | `/api/refund/{refundNo}/sync` | 管理员查询渠道退款结果（退款中补偿） |
| POST | `/api/refund/{refundNo}/cancel` | 买家撤回待审批的退款申请 |
| GET | `/api/refund/list` | 退款单列表；管理员可查看全部 |
| GET | `/api/refund/detail?refundNo=` | 退款单详情 |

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
- 这是本地学习演示项目，尚未包含按商品明细退款、优惠券、地址簿、物流、分页和完整管理员前端。
- 演示环境默认使用模拟支付网关，不要用于真实收款。

## 恢复来源

该项目从 Trae 本地文件历史和分享记录恢复，详见 `RECOVERY-NOTES.md` 与 `RECOVERY-MANIFEST.json`。原仓库的 Git 元数据、部署目录和部分历史文件未恢复。
