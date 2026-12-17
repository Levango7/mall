# 前端收口与运营闭环契约（P0）

## 1. 目标与范围

本轮不新增业务域，只把已完成的 SKU、优惠券、订单后端能力接到页面，并补齐优惠券最小运营闭环。

范围内：

- 商品详情页与 SKU 规格选择，修复有 SKU 商品无法加购。
- 结算页选择优惠券、试算抵扣并随订单提交。
- 订单页分页、状态筛选、支付倒计时、改收货信息、再次购买、删除终态订单。
- 管理员发货填写物流公司与运单号，订单展示物流与完成时间。
- 领券中心、管理端优惠券模板创建与启停、演示券种子数据。
- README、接口与状态机契约、前端冒烟测试。

范围外（后续迭代）：

- 商品搜索/分类运营、商品评价、收藏、地址簿、退货换货、物流轨迹。
- 指定商品/类目优惠券的后台配置（已于 2026-12-17 补齐，见 README 优惠券接口与功能说明）。
- 真实微信/抖音/支付宝商户交易与公网回调验收。

## 2. 页面契约

| 页面 | 入口 | 关键能力 |
|---|---|---|
| `product-detail.html?id=` | 首页商品卡片/查看详情 | 商品信息、规格选择、SKU 价格与库存、加入购物车 |
| `cart.html` | 导航 | 勾选、改数量、删除、去结算 |
| `checkout.html?cartIds=` | 购物车去结算 | 收货信息、可用券选择、试算金额、提交订单 |
| `order.html` | 导航 | 分页列表、状态筛选、倒计时、详情、支付、取消、改地址、再次购买、删除、退款、管理员发货 |
| `coupon-center.html` | 导航“领券中心” | 可领取券列表与领取状态；我的优惠券页签按状态筛选并展示关联订单 |
| `admin-coupon.html` | 管理员导航“优惠券管理” | 模板列表、创建全场/指定商品/指定类目券、发放/停用 |
| `admin-review.html` | 管理员导航“评价管理” | 评价分页筛选、商家回复/修改/清除、隐藏/恢复展示，隐藏后不计入公开列表与平均分 |
| `admin-dashboard.html` | 管理员导航“工作台” | 经营概览：商品与低库存预警、订单状态与最近订单、售后退款/工单/异常支付/待回复评价待办 |

通用约束：

- 页面只通过 `common.js` 的 `Shop.api` 访问后端；401 统一跳转登录。
- 中文错误信息直接展示后端 `message`，不吞掉 4xx/5xx。
- 所有金额展示使用 `Shop.money`，时间展示使用 `Shop.formatDate`。

## 3. API 契约

以 README「主要 API」为准，本页只补充本轮新增：

| 方法 | 路径 | 说明 |
|---|---|---|
| GET | `/api/product/{productId}/skus` | 返回 `hasSku/specs/skus` |
| POST | `/api/cart/add?productId=&skuId=&quantity=` | `hasSku=true` 时 `skuId` 必填 |
| GET | `/api/coupon/available` | 领券中心；含 `canClaim/claimBlockedReason/claimedByUser` |
| POST | `/api/coupon/claim?templateId=` | 领取；超过每人限领返回 409 |
| POST | `/api/coupon/trial` | 入参 `cartIds`、可选 `userCouponId`；返回可用券与应付金额 |
| GET | `/api/order/page?page=&size=&status=&userId=` | `PageView`：`items/page/size/total/totalPages` |
| PUT | `/api/order/{id}/address` | 仅待支付、仅订单所有者 |
| POST | `/api/order/{id}/rebuy` | 失效商品跳过；全部失效返回 `REBUY_UNAVAILABLE` |
| DELETE | `/api/order/{id}` | 仅已取消/已完成/已退款，软删除 |
| PUT | `/api/order/{id}/status?action=SHIP&shippingCompany=&shippingNo=` | 管理员；物流两项必填 |
| GET | `/api/admin/coupon/templates?status=` | 管理员模板列表 |
| POST | `/api/admin/coupon/templates` | 管理员创建；`scopeType=1/2/3`，范围券通过 `targetIds` 提交商品/类目 ID |
| PUT | `/api/admin/coupon/templates/{id}/status?status=` | 0 草稿、1 发放中、2 停用 |
| GET | `/api/admin/review/page?page=&size=&productId=&status=&keyword=` | 管理员：商品评价分页筛选 |
| PUT | `/api/admin/review/{id}/status?status=` | 管理员：0 隐藏、1 恢复展示；隐藏评价不计入公开列表与平均分 |
| PUT | `/api/admin/review/{id}/reply` | 管理员：保存/清除商家回复（`replyContent` 最多 300 字符，空字符串清除）；回复随评价公开展示 |
| GET | `/api/admin/dashboard` | 管理员：经营概览，实时聚合用户、商品、订单、退款、工单、支付与评价统计 |

## 4. 状态机契约

订单：

```text
0 待支付 --支付成功--> 1 已支付 --SHIP--> 2 已发货 --CONFIRM--> 3 已完成
0 待支付 --CANCEL/超时--> 4 已取消
1/2/3 --退款成功--> 5 已退款（部分退款保持原状态）
```

约束：

- 支付成功只由支付回调或主动查单驱动，客户端不能直接 `PAY`。
- 取消待支付订单：回补库存、释放优惠券、关闭支付单。
- 软删除只影响用户侧列表/详情，不删除订单、支付、退款记录。
- 详情倒计时只对待支付返回正数 `remainingSeconds`；超时后由定时任务关单。

优惠券：

```text
模板：0 草稿 --发放--> 1 发放中 --停用--> 2 停用
用户券：0 未使用 --下单锁定--> 1 已锁定 --支付成功--> 2 已使用
                      └--取消/超时--> 0 未使用
         2 已使用 --整单退款--> 0 未使用（按退款规则）
```

约束：

- 同一订单最多使用一张优惠券；优惠券不可叠加。
- 试算只返回当前用户已领取且在有效期内的券；不可用券返回原因。
- 管理端可创建全场券、指定商品券和指定类目券；范围目标必须存在，试算与下单按 `coupon_scope` 过滤可优惠商品并分摊。

## 5. 发货与物流契约

- `SHIP` 仅管理员可执行，且订单必须为已支付。
- `shippingCompany`、`shippingNo` 均必填；成功写入 `ship_time`。
- `CONFIRM` 仅订单所有者、已发货状态可执行；成功写入 `complete_time`。
- 订单详情/列表返回 `shippingCompany/shippingNo/shipTime/completeTime`。

## 6. 验收清单

- 首页有 SKU 商品显示“选择规格”，详情页可切换规格并加购。
- 领券中心可看到种子券并领取；重复领取显示已达上限。
- 结算页自动选择最优券、可切换/不使用券，应付金额随之变化。
- 下单后详情显示倒计时、优惠明细、支付单信息。
- 订单页可分页、按状态筛选；待支付可改地址/取消；已取消可再次购买/删除。
- 管理员可在订单详情填写物流公司/运单号发货，发货后展示物流信息。
- 管理端可创建 50 减 8 券并停用，列表状态即时更新。
- 全量后端测试通过，前端关键页冒烟测试通过。

## 7. P1 增量：商品分类、商品/SKU 管理与地址簿

### 7.1 页面契约

| 页面 | 入口 | 关键能力 |
|---|---|---|
| `index.html` | 导航“首页” | 关键词搜索、分类筛选、价格区间筛选、排序（默认/最新/价格升降序）、分页；保留 SKU 商品“选择规格”入口 |
| `admin-product.html` | 管理员导航“商品管理” | 商品搜索/分页、新建、编辑、删除/下架、SKU 配置弹窗 |
| `address.html` | 登录用户导航“地址簿” | 地址新增、编辑、删除、设默认 |
| `checkout.html` | 购物车去结算 | 地址簿下拉选择、内嵌新增地址；手填信息仍可覆盖 |

### 7.2 API 契约

| 方法 | 路径 | 说明 |
|---|---|---|
| GET | `/api/category/list` | 公开：启用分类，按 `sortNo` 排序 |
| GET | `/api/category/admin/list` | 管理员：全部分类 |
| POST | `/api/category/add` | 管理员：新增分类；名称唯一 |
| PUT | `/api/category/update/{id}` | 管理员：编辑分类名称、排序、启停 |
| DELETE | `/api/category/delete/{id}` | 管理员：删除分类；有商品引用返回 409 `CATEGORY_IN_USE` |
| GET | `/api/product/page?page=&size=&keyword=&categoryId=&minPrice=&maxPrice=&sort=` | 公开：仅上架商品，`keyword` 匹配名称/描述，支持价格闭区间与排序（default/newest/price_asc/price_desc） |
| GET | `/api/product/admin/page?...&status=` | 管理员：全状态商品分页 |
| GET | `/api/product/{productId}/skus` | 公开：规格与 SKU 列表 |
| POST | `/api/product/{productId}/skus/config` | 管理员：仅无 SKU 商品可配置，重复配置返回 409 `SKU_ALREADY_CONFIGURED` |
| PUT | `/api/product/{productId}/skus/{skuId}` | 管理员：更新 SKU 价格/库存/图片/状态，并回写商品展示价与汇总库存 |
| GET | `/api/user/address/list` | 当前用户地址簿 |
| POST | `/api/user/address/add` | 新增；第一条自动默认，最多 20 条 |
| PUT | `/api/user/address/update/{id}` | 编辑；仅本人 |
| DELETE | `/api/user/address/delete/{id}` | 软删除；默认地址删除后自动补位 |
| POST | `/api/user/address/default/{id}` | 设为默认；每用户最多一个默认地址 |

### 7.3 业务约束

- `category` 为独立字典表，`product.category_id` 保持整数且不建外键，兼容历史分类值。
- 商品新增/编辑校验分类存在；有 SKU 商品的价格与库存以 `product_sku` 为准，商品表单不可覆盖。
- 删除商品：无 SKU 物理删除；有 SKU 转下架，保留历史订单与 SKU 关系。
- SKU 配置提交后不可重复配置；组合必须为每个规格项各选一个值且不重复。
- 地址簿归属校验失败统一返回 404；下单仍写订单收货快照，不依赖地址簿后续变化。

### 7.4 验收清单

- 首页可按关键词/分类筛选，分页可用，公开访问无需登录。
- 管理员可创建商品，并在管理页为其配置两规格 SKU；再次配置被拒绝，SKU 价格库存可修改。
- 管理员搜索/筛选商品，删除无 SKU 商品成功，删除有 SKU 商品转为下架。
- 分类被商品引用时无法删除，解除引用后可删除。
- 结算页可选中地址簿默认地址并自动填充，也可新增地址后立即选中。
- 地址新增/编辑/删除/设默认正常，越权操作返回 404。
- 新增后端集成测试与前端冒烟测试通过，全量回归通过。
