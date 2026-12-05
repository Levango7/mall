# 电商下单闭环与安全底线 - 独立审查

- [x] CP-R1: 认证与授权边界有效，匿名默认拒绝，订单/购物车归属和管理员商品权限不可绕过。
  - **Type**: `rule`
  - **Covers**: AC-1, TR-1.1, TR-2.1, TR-4.1
  - **Evidence**: R3 独立复验通过：匿名 API 实测 401，买家写商品 403、跨用户订单 3 返回 404；默认拦截 `/api/**`，购物车/订单按 userId 归属，商品写校验管理员。

- [x] CP-R2: 密码使用 BCrypt，用户响应和 Session 不暴露密码，重复用户名与错误密码处理正确。
  - **Type**: `rule`
  - **Covers**: AC-2, TR-1.2
  - **Evidence**: R3 独立复验通过：BCrypt 哈希、注册/登录/info 无 password、错误密码 401、重名 409 均有测试断言；F6 当时为注册响应 ID 未回填的 advisory，已于后续修复并验证。

- [x] CP-R3: 结算与下单金额、名称、价格均来自服务端；库存不足、下架、非法数量和越权购物车项不能生成有效订单。
  - **Type**: `rule`
  - **Covers**: AC-3, TR-2.1, TR-2.2, TR-2.3, TR-3.1
  - **Evidence**: R3 独立复验通过：伪造金额/商品项不影响 11797.00 与两条明细；库存不足无订单且保留购物车；批量查商品和条件扣库存 SQL 已复核，未见回退。

- [x] CP-R4: 下单事务覆盖订单、明细、库存和购物车清理，幂等按用户隔离，库存条件更新防止超卖。
  - **Type**: `rule`
  - **Covers**: AC-4, TR-3.2, TR-3.3
  - **Evidence**: R3 独立复验通过：真实服务双线程同键测试断言同 orderId、1 单、1 明细、库存仅扣 1；故障注入回滚、唯一约束和用户隔离存在；R2 同键用例额外重复 5 轮通过。

- [x] CP-R5: 订单列表和详情按身份过滤且包含明细，状态机拒绝非法迁移，取消仅回补一次库存。
  - **Type**: `rule`
  - **Covers**: AC-5, TR-3.4, TR-4.1, TR-4.2
  - **Evidence**: R3 独立复验通过：` CaNcEl ` 规范化、冲突后查回原单、订单归属和状态机代码/测试均确认，取消只回补一次；支付/发货/收货矩阵及越权测试通过。

- [x] CP-R6: 浏览器主链路、401 跳转、重复提交和动态文本安全渲染均有实际证据，前后端 API 契约一致。
  - **Type**: `rule`
  - **Covers**: AC-6, TR-5.1, TR-5.2, TR-5.3, TR-7.2, TR-7.3, TR-7.4
  - **Evidence**: R3 独立浏览器验证匿名订单页跳登录；新买家 `r31796424831025` 完成注册→登录→加购→勾选→结算→提交→详情刷新→支付→列表。订单 3／`ORD179642499488453E5528D` 为 ¥7999.00、iPhone×1，收件信息完整，刷新可读，支付后为“已支付”。独立双击提交最终仅 1 单、购物车 0；请求途中 disabled 由实施方 R2/R3 补证观察及 `submitting` 守卫佐证。R3 独立创建商品 10 的 XSS 载荷，确认仅文本显示、恶意 img=0、标记未执行，随后删除并恢复 8 项；角色按钮复验通过。

- [x] CP-U1: 代码结构、错误契约、测试可信度和文档达到可维护的学习项目标准。
  - **Type**: `rubric`
  - **Covers**: AC-7, TR-1.3, TR-5.4, TR-6.1, TR-6.2, TR-6.3, TR-7.1
  - **Scale**: 1-5
  - **Anchors**: 1 = 逻辑重复/安全边界零散/仅编译成功；3 = 主流程可测试但存在明显结构或验证缺口；5 = DTO、异常、身份和事务边界清晰，关键规则均有独立可重复证据，文档与运行方式一致。
  - **Pass Threshold**: >= 4
  - **Evidence**: R3 评分 4/5，达到阈值；结构、异常、身份和事务边界清晰，9 项测试无跳过。扣分点为 UI 主链路尚无仓库内自动化、少量列表/不可购分支缺少直接断言；TR-1.3=4，TR-5.4=4。TR-6.2 已由 `mvn clean package` 成功、jar 时间/大小/内容哈希、PID 29724 启动和实际 HTTP 资源核验共同满足；TR-6.1 由 R3 `mvn.cmd test` 的 9/0/0/0 结果满足，TR-6.3 由 README 与实际配置核对满足。

## Review History

### Review R1
- **Result**: `fail`
- **Evidence**: 独立审查员运行 `mvn test`，8 项测试通过；静态与对抗性审查发现 F1、F2、F3 三个 actionable 问题。F4（H2 控制台）和 F5（并发测试范围）为 advisory。
- **Findings**:
  - F1 `actionable` / 高：`OrderServiceImpl.changeStatus` 使用未规范化的 action 判断是否回补库存，` CANCEL ` 会导致状态取消但不回补。
  - F2 `actionable` / 中：并发同幂等键请求可能得到唯一约束或购物车冲突，而非同一 orderId；需在事务回滚后复查并返回原订单。
  - F3 `actionable` / 低：管理员 UI 显示 PAY/CANCEL/CONFIRM，与后端禁止管理员买家操作冲突。
  - F4 `advisory` / 中：H2 控制台匿名可达且空 SA 密码，建议默认仅本机或关闭。
  - F5 `advisory` / 低：现有并发测试只验证条件库存 SQL，不是完整服务层并发下单验证；I-2 已增加真实服务层并发测试，R2 额外重复 5 轮通过。

### Review R2
- **Result**: `blocked`
- **Evidence**: 全新独立审查员运行 `mvn.cmd test` 两次，均为 9 tests、0 failures/errors/skipped、BUILD SUCCESS（6+1+2）；同键并发用例额外重复 5 轮通过，并观察到真实冲突恢复日志。只读复核和 HTTP 检查确认 CP-R1～R5 通过，CP-U1 为 4/5。
- **Checkpoint Results**: CP-R1～R5 `pass`；CP-R6 `blocked`；CP-U1 `pass`（4/5）。AC-1～AC-5 有独立证据，AC-6 因 UI 写链路、重复提交及 XSS 未在该轮运行而阻塞，AC-7 达到阈值。
- **Findings**: 无新的可利用安全或数据一致性问题；R1 F1～F5 均已闭环。
  - F6 `advisory` / 低：`UserMapper.xml` 的用户 insert 未回填主键，注册响应 `data.id` 为 null，而登录/info 有 ID；当前页面不依赖该字段，无需回归 issue，后续可补 `useGeneratedKeys` 或明确注册响应契约。
- **Blocked By**: 审查员受只读职责限制，未在 R2 实际执行买家 UI 写链路、重复点击、XSS 运行时复验，也未重新运行 `mvn package`；历史任务证据不能替代该轮独立验证。
- **Resume When**: 实施方补充上述可复现运行证据和新打包结果，且全新 R3 审查员能够核验这些证据及必要的实时页面后，重新评审 CP-R6 与 TR-6.2。

### Review R3
- **Result**: `pass`
- **Evidence**: 全新独立审查员运行 `mvn.cmd test`，2026-12-05 06:50:48 BUILD SUCCESS，Tests run: 9、Failures: 0、Errors: 0、Skipped: 0（ECommerce 6 + Rollback 1 + Transaction 2），三份 TEST XML 一致。核验 `target/e-commerce-1.0-SNAPSHOT.jar` 为 2026-12-05 06:38:51 构建、24,878,532 字节；jar 内页面/类与源码或 `target/classes` 哈希一致，PID 29724 于 06:39 以该 jar 启动，HTTP 静态资源与源码一致。
- **Checkpoint Results**: CP-R1～R6 全部 `pass`；CP-U1 `pass`，评分 4/5。AC-1～AC-5 由真实 HTTP 和 9 项测试支撑；AC-6 由独立浏览器主链路、匿名跳转、角色按钮、双击最终一单和 XSS 实测支撑；AC-7 达到阈值。
- **Browser Evidence**: 新买家 `r31796424831025` 完成注册→登录→加购→勾选→结算→提交→详情刷新→支付→列表；订单 3／`ORD179642499488453E5528D` 总额 ¥7999.00、iPhone×1，支付后状态“已支付”。管理员仅对已支付订单显示 SHIP，普通买家无 SHIP。独立创建商品 10 的 XSS 载荷后确认原文显示、`childElementCount=0`、恶意 img=0、标记未执行，随后删除并恢复 8 项商品。
- **Findings**: 无 actionable finding，无 blocked check；R1 F1～F5 未见回退。仅保留 F6 `advisory` / 低：注册响应 `data.id=null`，不影响当前页面或验收，无需新增修复 issue。
- **Residual Verification Limits**: R3 未在请求途中直接截取按钮 disabled，独立确认了双击最终仅 1 单；该瞬时状态由实施方延迟代理实测 `disabled=true` / “正在提交订单...”及源码守卫共同证明。R3 未重新 package（避免覆盖运行中的 jar），但通过 jar 时间、内容哈希、进程和实际 HTTP 完成核验。UI 主链路尚未固化为仓库内自动化测试，少量列表/不可购分支缺少直接断言，作为 CP-U1 扣分原因而非阻塞项。
- **Completion Decision**: 所有 Task 1–7 与 Issue I-1～I-4 均为 `completed`，所有必需检查点已勾选，最新 Review 为 `pass`，规格工作流结束。
- **Follow-up F6 Fixed (2026-12-05)**: `UserMapper.xml` 的 `insert` 增加 `useGeneratedKeys="true" keyProperty="id" keyColumn="id"`；`passwordsAreHashedAndNeverReturned` 增加注册 `data.id` 为数字、正数且等于数据库 ID 的断言。完整 `mvn test` 为 9 项通过、0 失败/错误/跳过，`mvn package -DskipTests` 成功。新 jar 在 18080 实测注册 `id=2`，登录与 `/user/info` 均为 2，响应不含 password。此记录是 R3 后的小范围修复补证，不改变 R3 历史结果。
