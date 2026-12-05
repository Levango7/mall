# 部分退款扩展与安全加固 - 实施计划

## Task 1: 部分退款数据模型与额度并发控制
- **Status**: `completed`
- **Completion Evidence**:
  - V4 迁移将唯一索引调整为仅 0/1 在途状态；RefundMapper 增加额度汇总与在途查询，PaymentMapper 增加支付单行锁。
  - `invalidAndExcessiveAmountsAreRejected`、`concurrentApplicationsCannotOverReserveOrCreateTwoInflightRefunds` 通过；并发两笔 5000.00 仅一笔成功且总额 5000.00。
- **Priority**: high
- **Depends On**: None
- **Description**:
  - 新增 V4 迁移：替换 V3 的"所有有效退款单唯一"索引为"仅待审批/退款中唯一"，允许同一支付单存在多笔成功退款。
  - 增加支付单行锁/退款汇总查询，申请时校验金额格式、剩余可退额度和在途状态。
  - 更新退款 DTO/视图，使申请金额可传入，返回支付金额、已退金额、剩余可退金额。
- **Acceptance Criteria Addressed**: AC-1, AC-3, AC-5
- **Test Requirements**:
  - `rule` TR-1.1: 超额、0、负数、超过两位小数均被拒绝且不新增记录，集成测试可查库证明。
  - `rule` TR-1.2: 两笔成功退款可共存，但同一支付单不能有两笔待审批/退款中记录；并发申请不透支额度。
- **Notes**: 不修改 V1/V2/V3；金额使用 BigDecimal。

## Task 2: 多次退款落账、库存与渠道结果补偿
- **Status**: `completed`
- **Completion Evidence**:
  - `multiplePartialRefundsOnlyRestoresStockOnFinalFullAmount` 通过：100.00 后订单仍已支付、库存 99；7899.00 后订单已退款、库存 100、两笔成功记录。
  - `uncertainChannelFailureKeepsProcessingAndSyncCanComplete`、`refundQueryWithMismatchedAmountDoesNotComplete` 通过；异常保持 status=1，金额不符拒绝落成功。
  - 重复成功落账在 `applyRefundSuccess` 内幂等返回，订单终态下不重复回补库存。
- **Priority**: high
- **Depends On**: Task 1
- **Description**:
  - 调整审批/拒绝/撤回/订单操作对"在途"和"成功"的判断。
  - 部分成功保留订单/支付单状态；累计退满才置终态并回补库存一次。
  - 区分明确渠道失败与不确定异常；不确定保持退款中，新增管理员退款查询同步接口。
  - 扩展网关退款查询，校验渠道成功金额与本地退款金额一致。
- **Acceptance Criteria Addressed**: AC-2, AC-3, AC-4, AC-5
- **Test Requirements**:
  - `rule` TR-2.1: 100.00 + 7899.00 两笔退款后状态为已退款、库存只增加一次；第一笔后状态不变。
  - `rule` TR-2.2: 渠道异常时退款单保持 1，不能重新申请；同步成功后正确落账；金额不一致不落成功。
  - `rule` TR-2.3: 重复审批/重复同步/重复支付回调不重复回补库存。
- **Notes**: 外部渠道调用不得处于数据库长事务中。

## Task 3: 退款前端与 README 同步
- **Status**: `completed`
- **Completion Evidence**:
  - order.html 金额输入校验、剩余额度、逐笔退款历史、管理员审批/拒绝/查单和买家撤回均已接入；README 已同步部分退款规则与 API。
  - 静态检查确认请求体使用用户输入的 `amount`，未保留整单硬编码；交互 Rubric 自评 4/5（原生 prompt 较简陋，但金额、额度、状态和操作入口清晰）。
- **Priority**: medium
- **Depends On**: Task 2
- **Description**:
  - 订单页支持输入退款金额、展示剩余可退金额与每笔退款历史；管理员可审批、拒绝、同步退款结果。
  - common.js 状态展示兼容部分退款后的原订单状态。
  - README 更新部分退款口径、状态机、API、环境变量和生产注意事项。
- **Acceptance Criteria Addressed**: AC-5, AC-8
- **Test Requirements**:
  - `rule` TR-3.1: 页面不存在硬编码整单金额，退款请求包含用户输入金额；退款历史按订单逐笔展示。
  - `rubric` TR-3.2: 交互清晰度；scale 1-5；1 = 无法完成多笔退款，3 = 可操作但状态不清，5 = 金额/剩余额度/每笔状态与审批操作清晰；threshold >= 4；证据为页面/脚本检查与冒烟记录。

## Task 4: CSRF、会话与安全响应头
- **Status**: `completed`
- **Completion Evidence**:
  - `SecurityBaselineIntegrationTest` 5 项通过：匿名/登录/注册 CSRF、错误 Token 拒绝、Session 与 Token 轮换、notify 无 Token 仍进入验签、安全头与错误收敛。
  - common.js 自动获取/携带 Token 并在 CSRF_INVALID 后刷新重试；模拟收银台表单加入 `_csrf`；Secure Cookie 与错误详情配置已加入。
- **Priority**: high
- **Depends On**: None
- **Description**:
  - 增加 Session 级 CSRF Token 获取接口、校验过滤器和登录后 Token 轮换；支付 notify 排除。
  - common.js 自动获取并在不安全请求头携带 Token；登录/注册同样覆盖。
  - 增加安全响应头过滤器、Secure Cookie 可配置项和错误详情收敛。
  - 功能测试默认关闭 CSRF 以隔离业务测试，另用独立 Spring 上下文开启 CSRF 做专项测试。
- **Acceptance Criteria Addressed**: AC-6, AC-7
- **Test Requirements**:
  - `rule` TR-4.1: 缺失/错误 Token 的登录、注册、订单、退款状态变更返回 403 且无业务写入；正确 Token 成功。
  - `rule` TR-4.2: 支付 notify 无 CSRF Token 仍可到达验签逻辑；安全头逐项存在；错误响应无堆栈/SQL。
  - `rule` TR-4.3: 登录会话固定防护保持有效，登录后旧 Session 不可用。
- **Notes**: 不引入 Spring Security；CSP 不得阻断本地脚本、Bootstrap CDN、axios 和支付宝收银台表单提交。

## Task 5: 登录限流与最终回归
- **Status**: `completed`
- **Completion Evidence**:
  - `SecurityBaselineIntegrationTest.repeatedLoginFailuresAreLockedAndSuccessClearsCounter` 通过：4 次失败后正确密码返回 429，成功登录清零。
  - 全量 `mvn test`：42 项，0 失败 0 错误；`mvn package` 成功，Flyway V4 在开发库执行成功。
  - 真实 HTTP：无 CSRF 注册返回 403；100.00 + 7899.00 两笔退款后订单 status=5、剩余额度 0；浏览器登录与订单页展示正常、控制台无错误。
  - Rubric 自评 5/5：迁移只新增 V4、测试可重复、README/API/环境变量一致，资金路径具备行锁与幂等。
- **Priority**: high
- **Depends On**: Task 4
- **Description**:
  - 增加基于用户名+来源 IP 的内存失败计数和临时锁定，成功清零；配置阈值与窗口。
  - 注册密码最小长度提升到 8（最大 72 不变），保持通用错误提示。
  - 清理测试数据 SQL 以包含 refund；运行全量测试、打包和真实服务 HTTP/浏览器冒烟。
- **Acceptance Criteria Addressed**: AC-7, AC-8
- **Test Requirements**:
  - `rule` TR-5.1: 达到失败阈值后即使密码正确也返回 429；成功登录会清除该组合计数；不同用户名互不影响。
  - `rule` TR-5.2: `mvn test` 全部通过，`mvn package` 成功，真实服务完成一笔部分退款和一次无 Token 拒绝。
  - `rubric` TR-5.3: 回归与交付质量；scale 1-5；anchors 同 AC-8；threshold >= 4；证据为测试报告、冒烟记录、git diff 和 README。

## Issue I-1: 修正支付宝退款成功与不确定结果判定
- **Status**: `completed`
- **Completion Evidence**:
  - RefundResult 增加 SUCCESS/FAILED/UNKNOWN；仅 fund_change=Y 成功，fund_change=N/缺失和 SYSTEM_ERROR 保持退款中。
  - `RefundGatewayResultTest.onlyFundChangeYIsSuccessAndSystemErrorIsUnknown` 通过。
- **Priority**: high
- **Depends On**: None
- **Discovered By**: Review R1
- **Description**:
  - 仅 `fund_change=Y` 视为退款成功；`fund_change=N`/缺失或 SYSTEM_ERROR 保持退款中，明确业务失败才置失败。
- **Acceptance Criteria Addressed**: AC-2, AC-4
- **Test Requirements**:
  - `rule` TR-I-1.1: 网关结果增加 UNKNOWN 分支，服务层对 UNKNOWN 不释放额度、不落成功；单元测试覆盖。

## Issue I-2: 补并发审批与重复同步幂等测试
- **Status**: `completed`
- **Completion Evidence**:
  - `concurrentApprovalsCallChannelOnceAndRestoreStockOnce` 通过：两并发审批仅 1 次渠道调用、1 笔成功、库存只回补一次；成功后 sync 返回 409 且库存不变。
- **Priority**: medium
- **Depends On**: I-1
- **Discovered By**: Review R1
- **Description**:
  - 确定性并发审批仅允许一次渠道调用和一次成功迁移；成功后的重复同步不重复落账/回补库存。
- **Acceptance Criteria Addressed**: AC-3
- **Test Requirements**:
  - `rule` TR-I-2.1: 两个并发 approve 仅一次渠道 refund 调用，另一个得到状态冲突；库存与成功记录只变化一次。
  - `rule` TR-I-2.2: 退款成功后 sync 返回冲突且不增加库存。

## Issue I-3: 登录限流改为原子预检并计数
- **Status**: `completed`
- **Completion Evidence**:
  - `tryAcquire` 在密码校验前通过 ConcurrentHashMap.compute 原子计数；成功登录清零，过期条目定期清理，超容量只部分淘汰。
  - `concurrentLoginAttemptsCannotBypassAtomicThreshold` 通过：阈值 4 时 10 个并发请求恰好 4 个通过，随后拒绝，清零后恢复。
- **Priority**: medium
- **Depends On**: None
- **Discovered By**: Review R1
- **Description**:
  - 密码校验前原子占用一次尝试额度，成功登录清零；增加并发阈值测试和 Map 容量清理。
- **Acceptance Criteria Addressed**: AC-7
- **Test Requirements**:
  - `rule` TR-I-3.1: 并发 10 次尝试、阈值 5 时恰好 5 次通过预检，其余被拒绝；成功登录清零。

## Issue I-4: 注册页密码规则同步为 8 位
- **Status**: `completed`
- **Completion Evidence**:
  - register.html 的 minlength 和提示均改为 8，与 RegisterRequest 一致。
- **Priority**: low
- **Depends On**: None
- **Discovered By**: Review R1
- **Description**:
  - register.html 输入框 minlength 与提示改为至少 8 位。
- **Acceptance Criteria Addressed**: AC-7
- **Test Requirements**:
  - `rule` TR-I-4.1: 页面 minlength=8 且提示与 RegisterRequest 一致。

## Issue I-5: 未知渠道错误码默认保持退款中
- **Status**: `completed`
- **Priority**: high
- **Depends On**: I-1
- **Discovered By**: Review R2
- **Description**:
  - 除明确业务拒绝码外，其余错误码（含 aop.unknow-error、20000、限流）一律 UNKNOWN；fund_change 缺失同样 UNKNOWN。
- **Acceptance Criteria Addressed**: AC-4
- **Test Requirements**:
  - `rule` TR-I-5.1: RefundGatewayResultTest 覆盖上述错误码并断言 UNKNOWN，明确交易不存在仍 FAILED。
- **Completion Evidence**:
  - 测试通过；README 同步说明。

## Issue I-6: 并发查单幂等与审批冲突断言
- **Status**: `completed`
- **Priority**: medium
- **Depends On**: I-2
- **Discovered By**: Review R2
- **Description**:
  - 两个并发 sync 均查询渠道，但只有一次成功迁移和一次库存回补；并发审批断言一方成功、一方状态冲突。
- **Acceptance Criteria Addressed**: AC-3
- **Test Requirements**:
  - `rule` TR-I-6.1: `concurrentSyncQueriesDoNotRestoreStockTwice` 通过，库存最终 100、成功退款单 1 笔。
  - `rule` TR-I-6.2: 并发审批 outcomes 同时包含 OK 与 BusinessException，渠道调用次数 1。
- **Completion Evidence**:
  - RefundIntegrationTest 16 项全部通过。

## Issue I-7: 登录计数容量保护不解除既有锁定
- **Status**: `completed`
- **Priority**: low
- **Depends On**: I-3
- **Discovered By**: Review R2
- **Description**:
  - 容量达到上限时对新用户名+IP 直接拒绝，不淘汰现有条目；仅清理已过期记录。
- **Acceptance Criteria Addressed**: AC-7
- **Test Requirements**:
  - `rule` TR-I-7.1: 代码审查确认不再移除未过期/锁定 key，新身份在容量满时 fail-closed。
- **Completion Evidence**:
  - LoginAttemptService.tryAcquire 已实现并通过编译及现有并发测试。

## Task 6: 独立审查问题修复（如需要）
- **Status**: `completed`
- **Completion Evidence**:
  - R1 的 I-1~I-4、R2 的 I-5~I-7 全部修复并补回归测试；R3 独立审查 pass，CP-R1~R5 全通过，CP-U1/U2 均 4/5。
  - 最终全量 46 项测试通过，0 失败/错误；审查记录见 review.md。
- **Priority**: high
- **Depends On**: Task 5
- **Description**:
  - 根据独立 Review 的可执行发现建立 Issue 并修复，完成后重新审查。
- **Acceptance Criteria Addressed**: AC-1 ~ AC-8
- **Test Requirements**:
  - `rule` TR-6.1: 每个 actionable finding 都有对应修复与回归测试，最新独立 Review 结果为 pass。
- **Notes**: 仅在 Review 产生问题时执行；无问题则记录审查通过。
