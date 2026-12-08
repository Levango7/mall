# P2-A 售后退款明细化与退货流程 - 实施计划

## Task 1: V11 数据迁移与售后基础模型
- **Status**: `completed`
- **Priority**: high
- **Depends On**: None
- **Description**:
  - 新增 `V11__after_sale_refund.sql`，为订单明细、订单、退款单增加售后字段，新建 `refund_item`，调整在途唯一索引。
  - 回填历史订单优惠分摊、历史订单退款模式、历史成功退款库存标记。
  - 新增/修改实体、Mapper 与 XML：`OrderItem`、`Order`、`Refund`、`RefundItem` 及对应查询和条件更新。
  - 扩展退款状态常量 6/7 与中文文案。
- **Acceptance Criteria Addressed**: AC-1, AC-4
- **Test Requirements**:
  - `rule` TR-1.1: 在已迁移测试库启动后，V11 校验成功；新增列、`refund_item`、在途唯一索引存在；历史退款订单 `refund_mode=1`、历史成功单 `stock_restored=TRUE`。证据为 Flyway 日志和 JDBC 断言。
  - `rule` TR-1.2: 历史订单 `SUM(order_item.discount_amount)` 等于订单 `discount_amount`，且每项分摊不超过原价小计。证据为迁移后 SQL 汇总断言。
  - `rule` TR-1.3: V1-V10 文件内容未被修改。证据为 Git diff 文件列表。
- **Notes**: 不建立 `refund_item` 对支付/退款的循环依赖；金额模式不写明细行。

## Task 2: 新订单优惠分摊与订单明细可退视图
- **Status**: `completed`
- **Priority**: high
- **Depends On**: Task 1
- **Description**:
  - 在 `OrderServiceImpl.createOrder` 中按券适用范围计算明细优惠分摊，尾差由最后一个适用明细承担。
  - 订单明细查询返回 `discountAmount/refundedQuantity/refundedAmount/refundableQuantity/refundableAmount`。
  - 增加明细行锁查询和累计退款数量/金额的条件更新方法，为申请与成功落账做准备。
- **Acceptance Criteria Addressed**: AC-2, AC-7
- **Test Requirements**:
  - `rule` TR-2.1: 多明细满减券、折扣券和指定范围券订单的明细分摊之和等于订单优惠，尾差按规则归属且不超过明细原价。证据为新增订单集成测试。
  - `rule` TR-2.2: 订单详情/分页中每个明细包含可退数量和可退金额，初始值等于购买数量和净金额。证据为 MockMvc JSON 断言。
  - `rule` TR-2.3: 不使用优惠券时所有明细优惠为 0，订单行为与现有测试一致。证据为既有订单测试。

## Task 3: 售后资格、试算与明细退款申请
- **Status**: `completed`
- **Priority**: high
- **Depends On**: Task 2
- **Description**:
  - 新增售后资格与试算 DTO、`GET /api/refund/order/{orderId}/refundable`、`POST /api/refund/quote`。
  - 扩展 `RefundApplyRequest` 支持 `refundType/items`，无 `items` 保持金额模式。
  - 在订单锁、支付单锁、明细行锁下完成订单状态、7 天窗口、退款类型、在途单、模式、数量和金额校验。
  - 保存退款单与 `refund_item`，固定 `order.refund_mode`，预留申请数量。
  - 明确失败/拒绝/撤回后释放预留数量的计算口径。
- **Acceptance Criteria Addressed**: AC-3, AC-4, AC-8
- **Test Requirements**:
  - `rule` TR-3.1: 合法单明细/多明细申请由服务器计算金额，`refund_item` 数量、优惠和退款金额正确；请求金额不一致时返回 409/400 且不落单。证据为集成测试。
  - `rule` TR-3.2: 超数量、重复明细、跨订单明细、非正整数、空 `items`、未支付/取消订单均被拒绝，事务回滚无退款单和明细。证据为参数化集成测试。
  - `rule` TR-3.3: 首笔申请固定退款模式；金额与明细模式不可混用；状态 0/1/6/7 的在途单阻止新申请，失败/拒绝/撤回后可重新申请。证据为状态与错误码测试。
  - `rule` TR-3.4: 已完成超过 7 天且有 `complete_time` 的订单不能申请；历史空 `complete_time` 订单不拦截；未发货订单不能选择退货退款。证据为时间边界与状态测试。

## Task 4: 退货物流与商家确认收货状态机
- **Status**: `completed`
- **Priority**: high
- **Depends On**: Task 3
- **Description**:
  - 增加买家 `POST /api/refund/{refundNo}/return-ship` 和管理员 `POST /api/refund/{refundNo}/confirm-receipt`。
  - 管理员同意退货退款时写入演示退货地址快照并进入状态 6；买家发货后进入 7；管理员收货后进入 1 并复用现有渠道退款调用。
  - 扩展拒绝、撤回、列表和详情的售后字段；保留原仅退款审批路径。
  - 增加可配置演示退货地址，默认值仅用于本地演示。
- **Acceptance Criteria Addressed**: AC-5, AC-8
- **Test Requirements**:
  - `rule` TR-4.1: 退货退款状态严格按 0→6→7→1→2 流转；缺少物流、越级确认、重复发货/收货、错误状态操作均返回 409。证据为状态机集成测试。
  - `rule` TR-4.2: 非订单用户不能填写退货物流，普通用户不能确认收货/审批；越权返回 404 或 403。证据为权限测试。
  - `rule` TR-4.3: 退货地址快照、退货物流公司/运单号/时间在详情中返回；渠道退款只在确认收货后发起。证据为 DTO 与测试桩调用记录。

## Task 5: 退款成功后的明细累计、库存、订单与优惠券
- **Status**: `completed`
- **Priority**: high
- **Depends On**: Task 4
- **Description**:
  - 重构退款成功落账：锁定退款单、支付单和订单，幂等更新明细已退数量/金额。
  - 按“未发货仅退款或退货退款成功”条件回补库存，并用 `stock_restored` 防止重复回补。
  - 部分退款保持订单状态；全部数量/净金额退完后订单置为已退款并调用现有返券逻辑。
  - 金额兼容模式保持原整单库存和返券行为。
- **Acceptance Criteria Addressed**: AC-6, AC-7, AC-8
- **Test Requirements**:
  - `rule` TR-5.1: 未发货仅退款和退货退款按明细数量回补商品/SKU 库存；已发货/已完成仅退款不回补；重复成功通知和重复查单只回补一次。证据为库存与 `stock_restored` 断言。
  - `rule` TR-5.2: 多笔部分退款累计数量/金额准确，最后一笔吸收尾差；未退完时订单状态不变且用户券仍为已使用。证据为多笔退款集成测试。
  - `rule` TR-5.3: 全部退完后订单状态为 5，优惠券按现有规则返还或过期；金额模式仍只在累计成功退款达到支付金额时执行整单库存回补与返券。证据为新旧模式对比测试。

## Task 6: 订单页售后申请与退货操作
- **Status**: `completed`
- **Completion Evidence**:
  - 订单页已加入明细勾选、数量、仅退款/退货退款、`/refund/quote` 自动试算、已退数量/金额、退货地址与物流展示。
  - 买家可填退货物流，管理员可确认收货并退款；旧金额入口保留。
  - `FrontendSmokeIntegrationTest.orderPageContainsItemizedAfterSaleAndReturnLogisticsContract` 通过；Node 内联脚本语法检查通过；目标后端测试通过。
- **Priority**: high
- **Depends On**: Task 5
- **Description**:
  - 在 `order.html` 售后区域增加“按商品申请”入口：明细勾选、数量、退款类型、试算金额和原因。
  - 展示每项已退数量/金额、售后状态、退货地址和退货物流。
  - 买家可在状态 6 填写退货物流；管理员可在状态 7 确认收货；保留旧金额申请入口作为兼容路径或明确的高级选项。
  - 补充 `FrontendSmokeIntegrationTest` 对新元素、新接口路径和状态文案的断言。
- **Acceptance Criteria Addressed**: AC-9
- **Test Requirements**:
  - `rule` TR-6.1: 页面包含明细选择、数量输入、退款类型、退货物流、确认收货和 `/refund/quote` 等关键契约；冒烟测试通过。证据为静态页测试。
  - `rubric` TR-6.2: 售后交互完整性；scale 1-5；1 为无法完成申请/退货，3 为流程可走但反馈不全，5 为明细金额、进度、地址、错误提示清晰且移动端可用；阈值 >=4；证据为浏览器关键路径验收。
  - `rule` TR-6.3: 无售后资格、存在在途单和部分退款时，页面展示与后端资格接口一致，不提供明显不可用操作。证据为浏览器或 DOM 状态验收。

## Task 7: 全量回归、文档与交付说明
- **Status**: `completed`
- **Completion Evidence**:
  - `mvn test`：143 项测试，Failures=0、Errors=0、Skipped=0，BUILD SUCCESS。
  - 原 `RefundIntegrationTest` 全部通过；新增 9 项售后测试、2 项优惠分摊测试、1 项前端冒烟。
  - README 已更新退款双模式、7 天窗口、库存/券规则、退货状态机、API 与测试数量。
  - V11 是新增迁移，V1-V10 未修改；未创建 Git commit。
- **Priority**: high
- **Depends On**: Task 6
- **Description**:
  - 运行新增售后测试、既有退款/订单/优惠券测试和全量测试，修复回归。
  - 更新 README、售后契约、默认规则和演示配置说明。
  - 清理仅用于验收的临时数据，不提交 Git commit。
- **Acceptance Criteria Addressed**: AC-1, AC-8, AC-10
- **Test Requirements**:
  - `rule` TR-7.1: `mvn test` 全量通过且 0 失败，原有 `RefundIntegrationTest` 通过。证据为 Maven 汇总和 surefire 报告。
  - `rule` TR-7.2: README 与 spec 明确默认 7 天窗口、库存/券规则、金额兼容模式、V11 表结构和退货状态机。证据为文档 diff。
  - `rule` TR-7.3: 最终变更不包含对 V1-V10 的修改，不包含临时测试脚本或无关产物。证据为 Git status/diff。

## Task 8: 独立评审问题修复与复验
- **Status**: `completed`
- **Completion Evidence**:
  - R1-1：新增 `sumInflightAmountsByOrderId`，资格、试算和订单详情统一扣减 0/1/6/7 在途金额；测试断言购买 3 件、在途 2 件后剩余 1 件/100 元。
  - R1-2：`findInflightByPaymentId` 覆盖状态 6/7；退货待发货、待收货均验证 `hasInflight=true` 且新申请返回 `REFUND_IN_PROGRESS`。
  - R1-3：订单数据返回后、渲染前加载售后截止时间，并以请求版本防止旧响应覆盖；超期只显示提示，不显示申请按钮。
  - R1-4：金额模式只保留“申请金额退款”；未固定模式时保留明细入口和兼容金额入口，明细模式不再显示旧金额入口。
  - 浏览器验收额外修复中文退货地址乱码，默认配置改为 Unicode 转义并增加中文响应断言；退货全链路、超期和金额模式分支均实测通过，临时数据已清理。
  - V11 历史核验：开发库迁移成功，V11 前 5 笔退款默认值正确，历史成功单均已标记库存处理，优惠分摊不一致和非法明细均为 0；V1-V10 无 diff。
  - 最终 `mvn test`：143 项，Failures=0、Errors=0、Skipped=0，BUILD SUCCESS。
  - 独立评审 R2：`pass`，无阻断交付问题；CP-U1=4/5。详见 `review.md`。
- **Priority**: high
- **Depends On**: Task 7
- **Description**:
  - 根据独立 Review 的 actionable findings 建立修复项，完成修复、补回归测试并复验。
  - 若 Review 无问题，则记录评审证据并关闭。
- **Acceptance Criteria Addressed**: AC-3, AC-4, AC-5, AC-6, AC-7, AC-10
- **Test Requirements**:
  - `rule` TR-8.1: 每个 actionable finding 都有对应修复和回归证据，复验通过；无未处理阻断问题。证据为 `review.md` 与任务完成记录。

## Task 9: V12 售后凭证与审计日志
- **Status**: `completed`
- **Completion Evidence**:
  - 新增 `V12__after_sale_evidence_and_audit.sql`：`refund_attachment`（`UNIQUE(refund_id, file_url)`、文件类型 CHECK、refund/user 外键）与 `refund_audit_log`（动作 CHECK、`refund_id/order_id` 时间索引）；V1–V11 未修改。
  - 新增实体、Mapper（含 XML）与 `RefundAttachmentService`；上传仅限待审批，单售后最多 5 个、单文件 5MB、允许 jpg/jpeg/png/webp/pdf，文件按 `uploads/refund/{refundId}/{UUID}.{ext}` 存储并经 `WebConfig` 静态映射。
  - `RefundServiceImpl` 在各状态流转处同事务写审计日志，记录动作、前后状态、操作人及身份；重复成功通知仅写一条 `CHANNEL_SUCCESS`。
  - `RefundController` 新增 `GET /api/refund/{refundNo}/audit-logs`、`POST/GET /api/refund/{refundNo}/attachments`、`DELETE /api/refund/{refundNo}/attachments/{attachmentId}`；异常映射补充 400 与 413。
  - 订单页申请弹窗支持凭证多选上传，退款记录提供“凭证”“售后进度”按需加载与待审批删除；`common.js` 新增 `assetUrl`。
  - `AfterSaleRefundIntegrationTest` 新增 3 项（总 12 项），`FrontendSmokeIntegrationTest` 8 项通过。
- **Priority**: high
- **Depends On**: Task 8
- **Description**:
  - 为售后申请补充凭证上传、列表、删除与审计时间线，前端订单页展示。
- **Acceptance Criteria Addressed**: AC-8, AC-9, AC-10
- **Test Requirements**:
  - `rule` TR-9.1: 凭证生命周期（上传/列表/删除）、归属与状态限制、数量/类型/大小校验有集成断言。证据为 `AfterSaleRefundIntegrationTest`。
  - `rule` TR-9.2: 审计日志与状态流转同事务落库，动作与操作人完整，重复通知不重复记账。证据为集成测试断言。
  - `rule` TR-9.3: 订单页包含凭证与时间线契约，接口路径与静态资源映射可访问。证据为前端冒烟与浏览器验收。

## Task 10: V12 全量回归与交付归档
- **Status**: `completed`
- **Completion Evidence**:
  - `mvn test`：146 项，Failures=0、Errors=0、Skipped=0，BUILD SUCCESS（2026-12-08 11:12:55）。
  - 浏览器 UI 验收：申请售后选择凭证并提交、凭证列表与图片访问、售后进度时间线、待审批删除凭证均通过；验收数据已清理，演示订单恢复原状。
  - 已生成《全量回归测试报告》：`测试报告-全量回归-2026-12-08.md`。
  - V1–V11 未修改，V12 为新增迁移。
- **Priority**: high
- **Depends On**: Task 9
- **Description**:
  - 执行全量回归、浏览器验收与交付归档。
- **Acceptance Criteria Addressed**: AC-10
- **Test Requirements**:
  - `rule` TR-10.1: 全量测试 0 失败且既有退款/订单/支付用例不回归。证据为 Maven 汇总与 surefire 报告。
  - `rule` TR-10.2: 关键售后 UI 路径在真实浏览器可完成。证据为浏览器验收记录与测试报告。
