# 电商下单闭环与安全底线 - 实施计划

## Task 1: 建立统一 API、认证上下文与密码安全
- **Status**: `completed`
- **Completion Evidence**:
  - `ECommerceIntegrationTest.protectedApisRejectAnonymousAndProductWritesRequireAdmin` 覆盖 401/403/管理员通过。
  - `passwordsAreHashedAndNeverReturned` 验证 BCrypt、响应无 password、错误密码 401、重复用户名 409。
  - 统一 `ApiResponse`、`BusinessException`、`GlobalExceptionHandler` 与 `WebConfig` 集中处理；编译和测试通过。
- **Priority**: high
- **Depends On**: None
- **Description**:
  - 增加统一响应、业务异常、全局异常处理和 Session 登录拦截器。
  - 从 Session 解析当前用户并在 Controller/Service 边界强制身份；写操作使用服务端 userId。
  - 引入 BCrypt 密码哈希、用户出参 DTO、登录 Session 重建和重复用户名冲突处理。
  - 配置 Cookie HttpOnly/SameSite；保留 H2 控制台和公开商品/注册登录路径。
- **Acceptance Criteria Addressed**: AC-1, AC-2, AC-7
- **Test Requirements**:
  - `rule` TR-1.1: 未登录访问受保护 API 返回 401 结构化错误；普通用户写商品返回 403；管理员通过；测试覆盖。
  - `rule` TR-1.2: 注册后数据库密码可由 BCrypt 匹配且不等于明文；注册、登录、info 响应均无 password；错误密码和重复用户名分别失败/409。
  - `rubric` TR-1.3: 认证与异常处理集中度；scale 1-5；anchors 1 = 各 Controller 自行判断且返回字符串，3 = 有部分公共处理但仍有漏网端点，5 = 所有受保护端点默认纳入统一策略且身份来源唯一；threshold >= 4；证据为代码和 MockMvc 测试。

## Task 2: 强化商品与购物车数据访问和归属规则
- **Status**: `completed`
- **Completion Evidence**:
  - `cartItemsCannotBeModifiedByAnotherUserAndQuantityIsValidated` 验证跨用户修改/删除返回 404、非法数量 400。
  - 结算接口一次性批量加载商品，返回数据库价格、小计、总额和可购状态；测试断言 11797.00 与两项明细。
  - `decreaseStock` 使用 `stock >= quantity AND status = 1` 条件更新，测试验证并发后库存不为负。
- **Priority**: high
- **Depends On**: Task 1
- **Description**:
  - 商品 Mapper 增加条件库存扣减/回补及管理查询所需方法；购物车 Mapper 增加按用户和 ID 查询、批量查询、原子加购和按用户/ID 删除。
  - 购物车服务校验数量、商品可购状态和资源归属；加购处理唯一约束。
  - 提供购物车结算 DTO 与服务端汇总，不信任前端价格。
- **Acceptance Criteria Addressed**: AC-1, AC-3, AC-4, AC-7
- **Test Requirements**:
  - `rule` TR-2.1: 修改/删除他人购物车项被拒绝，非法数量被拒绝，商品不存在/下架时有明确业务错误。
  - `rule` TR-2.2: 结算视图的商品价格、小计、总额、库存状态来自数据库；N 个购物车项只需有界查询，不按每项请求商品 HTTP 接口。
  - `rule` TR-2.3: 条件扣减库存 SQL 仅在库存充足且商品上架时影响一行，回补与删除只能作用于正确订单/用户范围。

## Task 3: 实现可信下单、事务、幂等与订单明细
- **Status**: `completed`
- **Completion Evidence**:
  - `checkoutAndOrderUseDatabasePricesAndSupportIdempotencyAndOwnership` 验证伪造金额/明细不被接受、总额 11797.00、两条明细、库存扣减、购物车清理、重复幂等返回同一订单、他人不可见。
  - `unavailableOrInsufficientStockCreatesNoOrderAndKeepsCart` 验证库存不足不生成订单且保留购物车。
  - `failureWhileWritingOrderItemsRollsBackOrderStockAndCart` 验证模拟明细写入异常时订单、库存、购物车全部回滚。
- **Priority**: high
- **Depends On**: Task 2
- **Description**:
  - 新增创建订单 DTO（购物车项 ID、收件信息、幂等键）和订单详情/明细 VO。
  - 在单一事务内校验购物车归属与商品、服务端计价、扣库存、写订单和明细、删除已购购物车项。
  - 增加幂等记录或唯一业务约束，防止同一用户重复请求生成第二笔订单。
  - 订单查询按用户过滤，详情组装明细；订单创建返回 orderId/orderNo。
- **Acceptance Criteria Addressed**: AC-3, AC-4, AC-5, AC-7
- **Test Requirements**:
  - `rule` TR-3.1: 伪造 totalAmount/price/productName 被忽略，订单总额与快照由服务端生成；非法商品/库存不足时不产生订单和明细。
  - `rule` TR-3.2: 两条明细成功落库且 order_id 正确；模拟明细失败时订单、库存、购物车均回滚。
  - `rule` TR-3.3: 同一用户同一幂等键重复提交返回同一订单且只有一笔；不同用户相同键互不影响。
  - `rule` TR-3.4: 订单列表仅含当前用户订单，详情含全部明细；越权详情被拒绝。

## Task 4: 实现订单状态机、取消回补与管理员发货
- **Status**: `completed`
- **Completion Evidence**:
  - `statusMachineAndCancelRestockAreEnforced` 验证支付、重复支付 409、普通用户发货 403、管理员发货、确认收货、终态取消拒绝。
  - 同测试验证取消库存回补一次，重复取消 409 且库存不重复增加。
- **Priority**: high
- **Depends On**: Task 3
- **Description**:
  - 集中定义订单状态及允许迁移，校验当前状态、操作者角色和订单归属。
  - 支付、取消、发货、确认收货使用条件更新或等价并发保护；取消只回补一次库存。
  - 管理员可查询全部订单并发货；普通用户不能执行发货。
- **Acceptance Criteria Addressed**: AC-1, AC-5, AC-4
- **Test Requirements**:
  - `rule` TR-4.1: 允许的状态迁移成功；跳步、终态变更、重复支付/取消及普通用户发货返回 409/403。
  - `rule` TR-4.2: 取消待支付订单后库存增加且再次取消不重复增加；已支付订单不能通过普通取消接口回补。

## Task 5: 打通前端结算、订单详情与安全渲染
- **Status**: `completed`
- **Completion Evidence**:
  - 浏览器实际完成注册→登录→iPhone 加购→勾选→结算→提交→订单明细→模拟支付→订单列表，7 个步骤全部 PASS，无控制台/网络错误。
  - 管理员创建含 `<img onerror=...>` 的商品名后，首页仅生成文本节点，`window.__xssExecuted` 不为 true、无恶意 img/onerror 属性；验证商品已删除。
  - 所有页面脚本通过 `node --check`，静态扫描无 `innerHTML`、`insertAdjacentHTML`、`eval`、旧订单接口或 localhost 硬编码。
  - 提交按钮有 busy/disabled 状态，幂等键在单次确认页加载中复用；401 统一跳转登录，错误以页面内提示展示。
- **Priority**: high
- **Depends On**: Task 3, Task 4
- **Description**:
  - 抽取公共 API 请求、认证状态、转义/DOM 文本和错误提示逻辑。
  - 购物车支持选择结算项并进入确认页；新增订单确认页或等价区域，展示服务端结算数据、收件表单和幂等提交。
  - 创建成功后跳转订单详情；订单页展示明细、总额、状态及合法操作，管理员入口仅按角色显示。
  - 消除动态数据 `innerHTML` 拼接，处理 401 跳转、按钮禁用和重复提交。
- **Acceptance Criteria Addressed**: AC-6, AC-7
- **Test Requirements**:
  - `rule` TR-5.1: 浏览器从购物车选择商品到支付/取消/详情的主链路成功，刷新订单详情仍可读取。
  - `rule` TR-5.2: 商品名、订单收件信息中的 HTML/脚本载荷仅作为文本显示，不执行；401 时跳转登录，失败响应显示 message。
  - `rule` TR-5.3: 提交按钮在请求期间禁用，重复点击/刷新重提不会创建多笔订单。
  - `rubric` TR-5.4: 页面可用性与一致性；scale 1-5；anchors 1 = 仍靠 alert 且断点明显，3 = 主流程可用但加载/错误状态不完整，5 = 主流程顺畅、状态反馈清晰、无重复代码失控；threshold >= 4；证据为浏览器验证和代码审查。

## Issue I-1: 规范化订单动作并保证取消回补
- **Status**: `completed`
- **Completion Evidence**:
  - `OrderStatus.Transition` 同时返回规范化 action 和 targetStatus，取消回补不再读取原始字符串。
  - `statusMachineAndCancelRestockAreEnforced` 新增 ` CaNcEl ` 新订单场景，验证状态取消且库存 +1；原订单重复取消仍为 409 且不重复回补。
  - R2 真实 jar/HTTP 复验：订单 1 使用 `action=%20CaNcEl%20` 返回 200，商品 1 库存下单前 100、取消后 100；重复 `CANCEL` 返回 409，库存仍为 100。
- **Priority**: high
- **Depends On**: Task 4
- **Discovered By**: Review R1 F1
- **Description**:
  - 状态机返回规范化动作或目标状态与动作上下文，库存回补使用同一规范化结果，不能直接比较原始 action。
  - 覆盖前后空白、大小写和重复取消。
- **Acceptance Criteria Addressed**: AC-5
- **Test Requirements**:
  - `rule` TR-I-1.1: `action=" CANCEL "` 或 `cancel` 成功取消且库存准确回补；重复取消 409 且不重复回补。

## Issue I-2: 并发幂等冲突后返回已有订单
- **Status**: `completed`
- **Completion Evidence**:
  - 下单改为 `TransactionTemplate` 显式事务；事务异常回滚后按 userId + idempotencyKey 复查，找到已提交订单则返回原 orderId，否则抛出原异常。
  - `concurrentRequestsWithSameIdempotencyKeyReturnOneOrder` 使用真实 OrderService 和双线程，断言无异常、两个相同 orderId、1 笔订单、1 条明细、购物车清空、库存仅扣 1。
  - 故障注入 mock 已移至独立 `OrderRollbackIntegrationTest`，避免污染正常 Mapper 上下文。
  - R2 真实 jar/HTTP 双会话同时提交同一幂等键：两请求均为 200 且返回订单 4；订单数 1、明细数量合计 1、商品 1 库存由 98 降至 97、购物车项为 0；服务日志记录一次并发冲突后的原订单恢复。
- **Priority**: high
- **Depends On**: Task 3
- **Discovered By**: Review R1 F2
- **Description**:
  - 将下单事务与外部入口分离；唯一键或购物车冲突导致事务回滚后，在新事务中按 userId + idempotencyKey 复查并返回已有订单。
  - 若复查仍无订单，再抛出原业务冲突；不能把其他错误误报为成功。
  - 增加真实服务层并发同 key 测试，断言相同 orderId、仅一笔订单、库存只扣一次。
- **Acceptance Criteria Addressed**: AC-4
- **Test Requirements**:
  - `rule` TR-I-2.1: 至少两个并发同 key 同购物车请求均返回同一 orderId（或明确可重试且最终一致，但本项目目标为同一 ID），订单数和库存扣减均为 1 份。
  - `rule` TR-I-2.2: 无已有幂等订单的真实库存不足/购物车冲突仍返回失败，不能伪装成功。

## Issue I-3: 管理员订单按钮与权限矩阵一致
- **Status**: `completed`
- **Completion Evidence**:
  - `order.html` 按 role 分流：管理员仅显示 SHIP（已支付）和详情，普通用户仅显示 PAY/CANCEL 或 CONFIRM。
  - 后端仍独立校验管理员/归属，不依赖前端隐藏。
  - R2 浏览器复验：管理员查看 2 笔订单，仅见 1 个“标记发货”（已支付订单 2）和 2 个“查看明细”，无买家操作；普通买家查看订单 3（已支付）仅有“查看明细”，无发货及其他状态按钮。
- **Priority**: medium
- **Depends On**: Task 5
- **Discovered By**: Review R1 F3
- **Description**:
  - 管理员仅显示发货和详情，不显示支付、取消、确认收货；普通用户保持现有合法操作。
- **Acceptance Criteria Addressed**: AC-1, AC-6
- **Test Requirements**:
  - `rule` TR-I-3.1: 静态/浏览器检查管理员页面无买家操作按钮，已支付订单显示发货按钮；普通用户不显示发货。

## Issue I-4: 收紧 H2 控制台默认暴露范围
- **Status**: `completed`
- **Completion Evidence**:
  - `spring.h2.console.enabled` 默认改为 false，仅 `APP_H2_CONSOLE_ENABLED=true` 时开启；README 已同步。
  - R2 对默认配置的运行实例请求 `GET /ecommerce/h2-console/`，实测 HTTP 404。
- **Priority**: low
- **Depends On**: Task 6
- **Discovered By**: Review R1 F4
- **Description**:
  - 默认仅绑定回环地址或关闭 H2 控制台；在 README 明确仅限本地使用，共享环境通过配置关闭。
- **Acceptance Criteria Addressed**: AC-7
- **Test Requirements**:
  - `rule` TR-I-4.1: 默认配置不再监听非回环地址或控制台默认关闭，文档说明覆盖方式。

## Task 6: 自动化测试、打包与恢复文档更新
- **Status**: `completed`
- **Completion Evidence**:
  - `mvn test` 报告 9 项测试通过、0 失败、0 错误、0 跳过：`ECommerceIntegrationTest` 6 项、`OrderTransactionIntegrationTest` 2 项、`OrderRollbackIntegrationTest` 1 项；覆盖授权、密码、计价、幂等、回滚、并发、状态机。
  - `mvn package` 成功生成可执行 jar；真实 jar 在 18080 启动，HTTP 验证结算 9898.00、两项订单明细、取消及幂等重放成功。R2 又在同一 jar 上完成规范化取消、真实双会话并发同幂等键和 H2 默认关闭复验。
  - R2 浏览器复验管理员/普通用户订单按钮及匿名订单页跳转；匿名访问 `order.html` 会跳转 `login.html`，登录后可访问订单页，但不自动返回原页面（现有实现限制，不违反 AC-6）。
  - README.md 已更新启动、测试、管理员账号、API、H2 数据边界；恢复说明保留历史来源。
- **Priority**: medium
- **Depends On**: Task 1, Task 2, Task 3, Task 4, Task 5
- **Description**:
  - 建立测试 application 配置和 H2 测试数据；补充服务、Mapper 集成和 MockMvc 测试。
  - 运行完整 `mvn test` 与 `mvn package`，启动打包产物做 HTTP/浏览器冒烟。
  - 更新 README/恢复说明中的启动、测试、管理员账号、H2 数据重置和已知限制。
- **Acceptance Criteria Addressed**: AC-1, AC-2, AC-3, AC-4, AC-5, AC-6, AC-7
- **Test Requirements**:
  - `rule` TR-6.1: `mvn test` 无失败、无跳过关键测试；测试不依赖外部服务，生成 Surefire 报告。
  - `rule` TR-6.2: `mvn package` 成功，使用 jar 启动后商品、登录、结算、下单和详情接口可访问。
  - `rule` TR-6.3: 文档中的路径、命令和账号均经过实际核对，明确 H2 重启清空和模拟支付边界。

## Task 7: 解除 R2 证据阻塞并准备 R3 复验
- **Status**: `completed`
- **Completion Evidence**:
  - `mvn clean package` 于 2026-12-05 06:38:51 +08:00 BUILD SUCCESS；Tests run: 9, Failures: 0, Errors: 0, Skipped: 0。新 jar 启动于 18080（PID 29724），启动日志确认 Tomcat `/ecommerce` 和 Started ECommerceApplication。
  - 新注册买家 `ui1796423983677` 完成登录、iPhone 加购、勾选和结算；确认页显示 1 项、合计 ¥7999.00。订单 1（`ORD1796424089093C26AEEFD`）创建后进入详情，刷新可读取 ¥7999.00、iPhone ×1 明细及待支付操作。
  - 第二次浏览器提交订单 2（`ORD1796424295734DCFC3F40`）时，通过仅延迟 `/api/order/create` 响应 1.5 秒的临时本地代理观察到提交按钮 `disabled=true`、文字“正在提交订单...”；双击后代理统计 `createRequests=1`、同一幂等键仅 1 个请求体。临时代理已停止并删除。
  - 使用代理捕获的原始请求体真实 HTTP 重放：重放返回 orderId=2 / 原订单号，重放前后该买家均为 2 笔订单（ID 2、1），购物车为 0。订单 2 在浏览器刷新详情后模拟支付成功，列表显示订单 2“已支付”、订单 1“待支付”，两笔总额均为 ¥7999.00；控制台无消息，相关 XHR 无错误且为 200。
  - 管理员创建临时商品 9，名称为 `<img src=x onerror="window.__xssExecuted='R3XSS1796424440708'">`；首页该文本精确显示，标题 `childElementCount=0`，`img[onerror], img[src="x"]` 数量为 0，`window.__xssExecuted` 为 undefined。商品 9 已通过管理员接口删除，商品列表恢复 8 项。
- **Priority**: high
- **Depends On**: Task 5, Task 6, Issue I-1～I-4
- **Description**:
  - 重新运行完整 `mvn clean package`，使用新 jar 启动独立验证实例。
  - 用真实浏览器完成买家注册/登录、加购、勾选、结算、提交、订单详情刷新、支付和订单列表。
  - 在提交期间观察按钮 busy/disabled，并验证同一确认页重复提交/刷新重提不产生第二笔订单。
  - 通过管理员创建含脚本载荷的商品，在首页验证仅为文本且未执行，随后删除测试商品。
  - 将可复现的订单号、请求结果、DOM/网络证据和 package 结果提供给全新 R3 审查员。
- **Acceptance Criteria Addressed**: AC-6, AC-7
- **Test Requirements**:
  - `rule` TR-7.1: 新 `mvn clean package` 成功，新 jar 在 18080 启动，核心页面和 API 可访问。
  - `rule` TR-7.2: 浏览器买家主链路及订单详情刷新成功，金额/明细/状态正确，无控制台或网络错误。
  - `rule` TR-7.3: 提交按钮在请求期间禁用；同一幂等确认页重复提交只产生一笔订单，刷新订单详情仍可读取。
  - `rule` TR-7.4: XSS 载荷只作为文本显示，不创建可执行元素且测试标记未触发；测试数据清理完成。
