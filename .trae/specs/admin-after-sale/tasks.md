# 管理员售后工作台 - 实施计划

## Task 1: 后端买家信息与列表契约增强
- **Status**: `completed`
- **Completion Evidence**:
  - `RefundView` 新增 `buyerUsername`；`RefundServiceImpl` 注入 `UserMapper`，`list`/`detail` 仅在管理员调用时填充买家用户名，买家调用保持 `null`。
  - 新增集成测试 `adminListAndDetailExposeBuyerUsernameOnlyToAdmin`：管理员列表/详情返回买家用户名；买家列表/详情字段为空；其他买家看不到他人售后单且详情 404。
  - `AfterSaleRefundIntegrationTest` 13 项、`RefundIntegrationTest` 19 项全部通过（Failures=0、Errors=0、Skipped=0）。
- **Priority**: high
- **Depends On**: None
- **Description**:
  - `RefundView` 增加 `buyerUsername` 字段；`RefundServiceImpl` 注入 `UserMapper`，仅管理员调用列表/详情时填充买家用户名，买家调用保持 `null`。
  - 保持 `GET /api/refund/list`、`GET /api/refund/detail` 路径与现有返回字段不变，仅新增字段。
- **Acceptance Criteria Addressed**: AC-2, AC-3, AC-6
- **Test Requirements**:
  - `rule` TR-1.1: 管理员列表与详情的 `buyerUsername` 与退款所属用户一致。证据为集成测试 JSON 断言。
  - `rule` TR-1.2: 买家列表/详情不返回他人数据，且 `buyerUsername` 为空。证据为越权与字段断言。

## Task 2: 页面骨架、导航与权限守卫
- **Status**: `completed`
- **Completion Evidence**:
  - 新增 `admin-refund.html`：页头、摘要卡片、状态/类型/关键字筛选、列表容器、分页占位与详情面板骨架。
  - `common.js` 管理员导航新增「售后工作台」，位于支付运营与优惠券管理之间。
  - 页面使用 `Shop.requireUser('admin-refund')` 守卫；非管理员展示「只有管理员可以访问售后工作台」并将列表置为「无权限查看售后数据」，未登录跳转登录页。
  - `FrontendSmokeIntegrationTest` 新增页面与导航契约断言，9 项全部通过。
  - 浏览器验证：买家访问显示无权提示且无导航入口；管理员访问显示「售后工作台」导航（当前页高亮）、摘要占位与「暂无售后单」空状态。
- **Priority**: high
- **Depends On**: Task 1
- **Description**:
  - 新增 `src/main/resources/static/admin-refund.html`，复用 Bootstrap、`common.js`、`common.css` 与现有管理页布局。
  - `common.js` 管理员导航新增「售后工作台」（`admin-refund.html`，key `admin-refund`）。
  - 页面使用 `Shop.requireUser('admin-refund')`，非管理员显示提示且不请求业务数据。
- **Acceptance Criteria Addressed**: AC-1
- **Test Requirements**:
  - `rule` TR-2.1: 管理员导航包含售后工作台，普通用户不渲染该入口。证据为前端冒烟断言。
  - `rubric` TR-2.2: 页面结构完整、错误与空状态清晰，桌面与窄屏可正常浏览；阈值 >=4。证据为浏览器验收。

## Task 3: 列表、摘要与筛选分页
- **Status**: `completed`
- **Completion Evidence**:
  - 工作台接入 `GET /api/refund/list`，渲染 4 个摘要卡片、售后表格（单号/订单号、买家、类型、金额、状态、申请时间、查看）与 10 条/页分页。
  - 状态、类型、关键字（退款单号/订单号/买家）筛选与重置生效；加载中、空列表、加载失败均有提示；状态徽标补充 6/7 配色。
  - `FrontendSmokeIntegrationTest` 扩展页面契约断言，9 项通过；内联脚本通过 Node 语法校验。
  - 浏览器验证（17 条数据）：摘要待审批 1、第 1/2 页 10 条、第 2/2 页 7 条；状态筛选已拒绝 11 条、关键字定位 1 条、类型退货退款 0 条并显示空提示；重置恢复 17 条；买家列显示 `uiuser_demo_1207`；查看按钮展示基础信息。
  - 验收数据已清理（删除 12 条测试售后及明细/审计，订单 11 恢复 `refund_mode=null`），页面回到 5 条历史成功售后。
- **Priority**: high
- **Depends On**: Task 2
- **Description**:
  - 调用 `GET /api/refund/list` 加载全量售后单；渲染摘要卡片（待审批、待买家退货、待商家收货、退款中）。
  - 筛选：状态、售后类型、关键字（退款单号/订单号/买家）；客户端分页 10 条/页。
  - 表格列：退款单号/订单号、买家、类型、退款金额、状态、申请时间、查看/处理入口。
- **Acceptance Criteria Addressed**: AC-2
- **Test Requirements**:
  - `rule` TR-3.1: 筛选与分页后的行数、摘要数量与数据一致；重置恢复全量。证据为页面函数与浏览器断言。
  - `rule` TR-3.2: 加载中、空列表、请求失败均有可见提示。证据为浏览器或 DOM 断言。

## Task 4: 详情面板
- **Status**: `completed`
- **Completion Evidence**:
  - 点击「查看」并行加载 `/refund/detail`、`/refund/{refundNo}/attachments`、`/refund/{refundNo}/audit-logs` 与 `/order/detail/{orderId}`（订单接口失败不阻断详情）。
  - 详情分区：基础信息（含买家、渠道、原因、审核备注）、金额信息（支付/本单/累计已退/在途/剩余）、商品明细（按 `orderItemId` 合并订单商品名称与 SKU，缺失降级为 `#id`）、退货信息、凭证、操作时间线；各区块含空状态。
  - 凭证链接使用 `Shop.assetUrl` 新窗口打开，展示大小、上传人身份与时间。
  - `FrontendSmokeIntegrationTest` 扩展详情契约断言，9 项通过；内联脚本 Node 语法校验通过。
  - 浏览器验证（退货退款、商品明细、1 凭证、2 条时间线）：金额 ¥7994/累计 ¥0/在途 ¥7994/剩余 ¥0；商品 iPhone 14 Pro 数量 1、原价 ¥7999、优惠 ¥5、实退 ¥7994；退货收件人/电话/地址正确；凭证 68 B 且静态访问返回 `200 image/png`；时间线展示「提交申请（— → 待审批）」与「同意售后（待审批 → 待买家退货）」及备注。
  - 验收数据已清理（退款/明细/凭证/审计与上传文件），订单 11 恢复 `refund_mode=null`，页面剩 5 条历史成功售后。
- **Priority**: high
- **Depends On**: Task 3
- **Description**:
  - 展开详情时并行加载：`/refund/detail`、`/refund/{refundNo}/attachments`、`/refund/{refundNo}/audit-logs`、`/order/detail/{orderId}`。
  - 展示基础信息、金额口径（本单/累计已退/在途/剩余）、商品明细（按 `orderItemId` 合并订单详情，缺失时降级）、退货信息、凭证与时间线。
  - 凭证链接使用 `Shop.assetUrl` 新窗口打开；各区块独立空状态。
- **Acceptance Criteria Addressed**: AC-3
- **Test Requirements**:
  - `rule` TR-4.1: 明细数量、优惠、实退与订单明细名称/SKU 正确合并展示。证据为浏览器断言。
  - `rule` TR-4.2: 时间线动作、操作人身份、备注与接口一致；凭证 URL 可访问。证据为浏览器断言。

## Task 5: 审批、收货与同步操作
- **Status**: `completed`
- **Completion Evidence**:
  - 详情面板新增「处理操作」：状态 0 显示同意/拒绝，状态 7 显示确认收货，状态 1 显示同步渠道状态，其余只读；采用内联二次确认面板，拒绝原因必填，提交期间按钮禁用。
  - 操作成功后刷新列表、摘要、详情与时间线；失败展示后端消息（409/403）。
  - `FrontendSmokeIntegrationTest` 扩展操作契约断言，9 项通过；内联脚本 Node 语法校验通过。
  - 浏览器验证：
    - 拒绝：原因为空时提示「拒绝原因不能为空」且状态不变；填写原因后状态变为已拒绝，时间线新增「拒绝售后（待审批 → 已拒绝）」及备注；
    - 同意：退货退款进入待买家退货，退货收件人/电话/地址回填，时间线新增同意记录；
    - 确认收货：买家填单进入待商家收货后，确认收货触发渠道退款，状态进入退款成功，时间线累计 5 条（申请/同意/填单/收货/渠道成功）；
    - 同步：临时置为退款中验证「同步渠道状态」按钮与确认面板，取消后状态保持；实际同步状态流转由 `RefundIntegrationTest` 覆盖（MOCK 渠道在确认收货时同步完成）。
  - 验收数据已清理并恢复基线：订单 11 恢复已发货与 `refund_mode=null`，支付状态、明细退款量、商品库存、优惠券及模板用量均还原。
- **Priority**: high
- **Depends On**: Task 4
- **Description**:
  - 按状态渲染操作：状态 0 同意/拒绝；状态 7 确认收货；状态 1 同步渠道状态；其余只读。
  - 拒绝原因必填并二次确认；同意/确认收货/同步二次确认；提交期间按钮禁用防重复。
  - 成功后刷新列表、摘要与详情（含时间线）；409/403 展示后端消息。
- **Acceptance Criteria Addressed**: AC-4, AC-5
- **Test Requirements**:
  - `rule` TR-5.1: 仅退款同意后状态 1、退货退款同意后状态 6、拒绝后状态 4，时间线新增对应动作。证据为集成测试与浏览器断言。
  - `rule` TR-5.2: 状态 7 确认收货进入 1，状态 1 同步后按渠道结果落 2/3/1；重复点击不产生重复请求。证据为浏览器与接口断言。

## Task 6: 自动化测试
- **Status**: `completed`
- **Completion Evidence**:
  - `FrontendSmokeIntegrationTest.adminRefundWorkbenchPageAndNavEntryAreServed`：断言页面标题、管理员守卫、导航入口、筛选/列表/详情/操作区标识、`/refund/list`、`/audit-logs`、`/attachments`、`/order/detail/` 及 同意/拒绝/确认收货/同步动作契约。
  - `AfterSaleRefundIntegrationTest.adminListAndDetailExposeBuyerUsernameOnlyToAdmin`：管理员列表/详情返回买家用户名；买家字段为空；其他买家列表为空且详情 404。
  - 目标测试合计 41 项全部通过：`AfterSaleRefundIntegrationTest` 13、`FrontendSmokeIntegrationTest` 9、`RefundIntegrationTest` 19（Failures=0、Errors=0、Skipped=0，BUILD SUCCESS）。
  - 页面内联脚本通过 Node 语法校验。
- **Priority**: high
- **Depends On**: Task 5
- **Description**:
  - `FrontendSmokeIntegrationTest` 增加 `admin-refund.html` 契约断言（接口路径、关键文案、导航入口）。
  - `AfterSaleRefundIntegrationTest` 增加管理员列表 `buyerUsername` 与买家隔离断言。
- **Acceptance Criteria Addressed**: AC-6
- **Test Requirements**:
  - `rule` TR-6.1: 页面契约与导航断言通过。证据为冒烟测试。
  - `rule` TR-6.2: 买家信息与权限断言通过。证据为集成测试。

## Task 7: 浏览器验收、全量回归与文档
- **Status**: `completed`
- **Completion Evidence**:
  - 浏览器验收：普通用户访问被拒且无导航入口；管理员导航进入工作台，摘要/筛选/分页/详情正常；拒绝原因校验与拒绝成功；退货退款同意后进入待买家退货；买家填单后确认收货并触发渠道退款成功，时间线累计 5 条；退款中「同步渠道状态」按钮与确认面板可正常展示和取消。
  - 全量回归：**148 项，Failures=0、Errors=0、Skipped=0，BUILD SUCCESS**（用时 1 分 29 秒）。
  - 回归中途 Docker Desktop 退出导致 PostgreSQL 连接中断，两组测试出现连接错误；恢复 Docker 与容器后重跑，全部通过，确认与代码无关。
  - README 已补充「售后工作台」章节、`buyerUsername` 字段说明、API 表更新与测试覆盖项，测试总数更新为 148。
  - 验收数据已清理，订单 11、支付、明细退款量、库存、优惠券与模板用量均恢复基线。
- **Priority**: high
- **Depends On**: Task 6
- **Description**:
  - 浏览器验收：管理员登录 → 工作台筛选待审批 → 同意/拒绝 → 退货单确认收货 → 同步渠道状态；普通用户访问被拒。
  - 清理验收临时数据；运行目标测试与全量 `mvn test`。
  - 更新 README 管理端入口与测试覆盖说明。
- **Acceptance Criteria Addressed**: AC-1 ~ AC-6
- **Test Requirements**:
  - `rule` TR-7.1: 关键路径全部通过且有截图/页面状态证据。证据为浏览器验收记录。
  - `rule` TR-7.2: 全量测试 0 失败、0 错误、0 跳过，既有退款/支付/订单用例无回归。证据为 Maven 汇总与 Surefire 报告。
