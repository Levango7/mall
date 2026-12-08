# 微信与抖音 H5 多渠道支付 - 实施计划

## Task 1: 渠道配置、注册表与可用渠道查询
- **Status**: `in_progress`
- **Priority**: high
- **Depends On**: None
- **Description**:
  - 扩展 `PaymentGatewayProperties`，为微信、抖音增加独立的 app-id、mch-id、商户私钥/私钥路径、证书序列号、平台公钥/证书及路径、公钥 ID、APIv3/接口加密密钥、网关和 H5 场景配置。
  - 保留 `ALIPAY_*`、`APP_PAYMENT_NOTIFY_URL`、`APP_PAYMENT_RETURN_URL` 和现有 `APP_PAYMENT_PROVIDER` 行为；明确 `auto`、单渠道及逗号分隔多渠道的启用规则，增加可选默认渠道。
  - 新增 `PaymentGatewayRegistry`，统一保存启用渠道、默认渠道和按 provider 获取实例的能力；未知、禁用或凭证不完整渠道必须快速失败或按 `auto` 规则跳过。
  - 新增匿名可访问的 `GET /api/payment/channels`，只返回 `provider`、显示名称和是否默认；不得返回任何凭证或密钥材料。
  - 密钥继续支持环境变量和仓库外文件，启动日志只记录渠道与网关，不记录密钥。
- **Acceptance Criteria Addressed**: AC-1、AC-9
- **Test Requirements**:
  - `rule` TR-1.1: `PaymentGatewaySelectionTest` 覆盖 auto 无凭证回退 MOCK、显式 mock、显式支付宝缺凭证失败、未知渠道失败、多个渠道同时启用及默认渠道选择。
  - `rule` TR-1.2: 渠道列表 API 匿名可访问，字段仅含安全元数据；对响应和启动日志做密钥片段断言，确保私钥、APIv3 密钥和加密密钥不出现。
  - `rubric` TR-1.3: 配置职责清晰度；scale 1-5；anchors 1 = 凭证读取和渠道选择散落且重复；3 = 可用但存在重复；5 = 配置归一化、凭证校验和注册表职责单一；threshold >= 4；evidence 为类结构与代码审查。
- **Notes**: 真实商户参数缺失时不得阻止 mock 测试启动；微信/抖音只有在各自必需参数完整时才可在 `auto` 下启用。

## Task 2: 支付单渠道路由与统一通知模型
- **Status**: `pending`
- **Priority**: high
- **Depends On**: Task 1
- **Description**:
  - 让 `PaymentServiceImpl`、`RefundServiceImpl` 从注册表按支付单/退款单的 `provider` 获取网关，不再使用单一全局网关；更新测试注入方式，避免跨渠道调用。
  - 扩展支付创建请求的可选 `provider`。同幂等键重复请求校验渠道一致；待支付单复用不得跨渠道；未传渠道的旧客户端使用默认渠道。
  - 扩展 `PaymentLaunchCommand`，加入客户端 IP、渠道回调地址、站点/H5 场景信息；支持“返回跳转 URL”和“返回表单 HTML”两种启动结果，微信/抖音使用前者，支付宝/MOCK 保持后者。
  - 引入与 HTTP 解耦的通知请求模型（渠道、原始 body、表单参数、请求头）和统一通知结果；保留现有支付宝 `/api/payment/notify` 表单路径，新增 `/api/payment/notify/wechat`、`/api/payment/notify/douyin` 以及退款事件识别所需的信息。
  - `PaymentUrlResolver` 能按渠道生成独立 notify 地址，并保留固定 `APP_PAYMENT_NOTIFY_URL` 的兼容语义；return 地址不得携带密钥或可信支付状态。
  - 保证订单 → 支付单 → 退款单的锁顺序和现有金额校验不变。
- **Acceptance Criteria Addressed**: AC-2、AC-5、AC-9
- **Test Requirements**:
  - `rule` TR-2.1: 集成测试验证创建时保存 provider、同幂等键同渠道返回原单、同幂等键不同渠道 409、未过期支付单跨渠道请求 409、越权访问仍为 404。
  - `rule` TR-2.2: 构造 ALIPAY/MOCK/WECHAT/DOUYIN 支付单并调用查单、退款或退款查询，断言只调用对应 provider 的网关；未知 provider 有明确错误且不改变资金状态。
  - `rule` TR-2.3: 现有 `PaymentIntegrationTest`、`RefundIntegrationTest`、支付宝回调与并发测试在改造后全部通过。
  - `rubric` TR-2.4: 路由抽象可维护性；scale 1-5；anchors 1 = 业务服务充满渠道分支；3 = 基本集中但模型仍混用表单和 JSON；5 = 路由与通知模型清晰且不改变订单状态机；threshold >= 4；evidence 为独立审查。
- **Notes**: 不修改已应用的 V1-V4 迁移；现有 `payment.provider` 长度足以保存 `WECHAT`/`DOUYIN`。若实现发现必须增加字段，再新增 V5 迁移并说明理由。

## Task 3: 微信支付 H5 适配器
- **Status**: `pending`
- **Priority**: high
- **Depends On**: Task 2
- **Description**:
  - 按微信 V3 普通商户协议实现 H5 下单 `POST /v3/pay/transactions/h5`、商户订单查单、退款和退款查询；使用已核实的官方 `wechatpay-java:0.2.17` 或官方 `WXPayUtility` 协议方式，不得编造版本。
  - 支持商户私钥签名、微信支付公钥或平台证书验签、APIv3 密钥 AES-256-GCM 回调解密；敏感配置只从环境变量/文件读取。
  - 请求包含 appid、mchid、description、out_trade_no、notify_url、整数分 amount、time_expire、payer_client_ip 和 `h5_info.type=Wap` 等必要字段；正确解析 `h5_url`、`transaction_id`、`trade_state` 和退款状态。
  - 对支付/退款通知完成签名头、时间戳、密文关联字段与解密校验；校验 appid、mchid、out_trade_no、total/payer 相关金额口径及退款单号。
  - 错误分类遵循现有 `RefundResult`：明确未受理的参数/交易错误为 FAILED；PROCESSING、系统错误、限流、未知响应和网络异常为 UNKNOWN；只有明确退款成功才返回 SUCCESS。
- **Acceptance Criteria Addressed**: AC-3、AC-5、AC-6
- **Test Requirements**:
  - `rule` TR-3.1: 使用本地假 HTTP 服务捕获请求，验证路径、方法、签名头、appid/mchid/out_trade_no、元转分、time_expire、notify_url 和 H5 scene；模拟成功响应并正确返回 `h5_url`。
  - `rule` TR-3.2: 使用测试 RSA 密钥和 32 字节 APIv3 密钥生成合法通知，覆盖验签、解密、成功支付、退款成功和处理中事件；错误签名、篡改密文、错误关联字段均被拒绝。
  - `rule` TR-3.3: 覆盖查单 SUCCESS/NOTPAY/CLOSED、金额不符、退款 SUCCESS/PROCESSING/ABNORMAL、明确业务拒绝和未知系统错误，断言映射后的统一结果。
  - `rule` TR-3.4: 所有测试只访问 localhost 假服务，不访问微信真实接口；测试私钥仅存在于测试代码临时生成或测试资源，不能使用真实凭证。
- **Notes**: 微信 SDK 若强制自动下载平台证书，应优先采用可注入 HTTP 客户端/公钥配置的方式；不能在测试启动时访问真实微信域名。

## Task 4: 抖音支付 H5 适配器
- **Status**: `pending`
- **Priority**: high
- **Depends On**: Task 2
- **Description**:
  - 按抖音支付普通商户协议实现 H5 下单 `POST /v1/trade/transactions/h5`、商户订单查单、退款 `POST /v1/trade/refund/domestic/refunds` 和退款查询；评估并使用已核实的 `io.github.douyinpay:douyinpay-java:1.0.14`，或基于其官方签名/通知组件实现。
  - 支持商户私钥、商户证书序列号、抖音支付平台证书/公钥、接口加密密钥及请求 Authorization 签名；记录 `X-Tt-Logid` 等定位信息但不记录敏感报文。
  - 请求包含 appid、mchid、description、out_trade_no、notify_url、整数分 amount、time_expire、payer_client_ip 和 `h5_info.type=Wap`；正确解析 `h5_url`、`transaction_id`、`trade_state`、`status` 与 `amount.refund`。
  - 验证 `douyinpay-signature`、`douyinpay-nonce`、`douyinpay-timestamp`、`douyinpay-serial` 和原始 body，使用 AES-256-GCM 解密通知；校验 appid/mchid/订单号/金额及退款请求号。
  - 同一 out_trade_no 和相同参数可重新获取短期有效的 h5_url；退款重复调用保持 out_request_no 幂等，不因为 HTTP 超时更换退款单号。
- **Acceptance Criteria Addressed**: AC-4、AC-5、AC-6
- **Test Requirements**:
  - `rule` TR-4.1: 使用本地假 HTTP 服务验证下单、查单、退款和退款查询的路径、查询参数、Authorization/签名组件、appid/mchid/out_trade_no、整数分金额、H5 scene 和过期时间。
  - `rule` TR-4.2: 使用临时测试密钥/证书和接口加密密钥构造合法支付/退款通知，覆盖验签解密、成功、处理中、错误签名、时间窗/序列号不符和密文篡改。
  - `rule` TR-4.3: 覆盖 trade_state SUCCESS/NOTPAY/CLOSED、金额不符、退款 SUCCESS/PROCESSING/CLOSED/ABNORMAL、明确业务拒绝、限流和系统错误的统一结果映射。
  - `rule` TR-4.4: 所有测试只访问 localhost 假服务，不访问抖音真实接口；不生成或保存任何真实商户证书。
- **Notes**: 抖音没有独立测试环境，因此本任务的完成证据只能是本地协议与集成测试，不能写成真实沙箱/真实付款通过。

## Task 5: 多渠道通知、退款闭环与并发加固
- **Status**: `pending`
- **Priority**: high
- **Depends On**: Task 3、Task 4
- **Description**:
  - 将微信/抖音支付通知和退款事件接入现有 `handleNotify`/退款落账服务；按事件类型分流，退款通知不得进入支付成功逻辑。
  - 为退款查询补充渠道返回的退款金额和渠道退款号，统一“成功金额口径”；支付查单和回调继续执行 AppID/商户号、out_trade_no、金额和状态校验。
  - 完善通知审计：只保存必要字段与脱敏摘要，未知支付单、签名失败、解密失败、金额不符、身份不符、重复通知和状态冲突均有可区分结果。
  - 增加多渠道并发支付通知、并发查单、并发审批和并发 sync 测试；确保同一订单只入账一次、库存只在全额退款成功后回补一次。
- **Acceptance Criteria Addressed**: AC-5、AC-6、AC-9
- **Test Requirements**:
  - `rule` TR-5.1: 微信、抖音各覆盖合法支付通知、重复通知、乱序/非成功通知、伪造或解密失败通知、身份/金额不符通知；订单与支付状态符合预期且审计结果可区分。
  - `rule` TR-5.2: 各覆盖一笔部分退款和剩余金额退款，验证累计额度、支付/订单终态及库存回补；处理中与金额不符的查单不会提前落成功。
  - `rule` TR-5.3: 并发测试证明同一支付单重复通知只产生一次成功状态转换，同一退款单渠道调用/成功落账满足现有幂等约束，全额退款库存只增加一次。
  - `rule` TR-5.4: 审计与日志不含私钥、APIv3/加密密钥、完整签名原文或完整解密报文；通过测试日志捕获和数据库字段检查。
  - `rubric` TR-5.5: 异常语义与资金安全可审查性；scale 1-5；anchors 1 = 未知错误被当失败或忽略；3 = 主要路径正确但审计/分类不完整；5 = 成功、失败、未知、重复和冲突语义清楚且有测试证据；threshold >= 4；evidence 为独立审查。

## Task 6: 手机端渠道选择与支付结果交互
- **Status**: `pending`
- **Priority**: medium
- **Depends On**: Task 2
- **Description**:
  - 订单页从 `/api/payment/channels` 加载可用渠道，提供微信、抖音、支付宝和 mock（仅本地）选择；旧接口返回空列表或失败时保留默认渠道兼容路径。
  - 创建支付时提交所选 provider，保留原幂等键生成和 CSRF 自动处理；对“已有待支付单请继续原渠道”等冲突给出明确提示。
  - 微信/抖音收银台返回 h5_url 后通过本站安全跳转进入渠道；支付结果页支持按 `paymentNo` 手动/受控触发状态查询，并展示未确认、成功、处理中及失败信息。
  - 保持 CSP、X-Frame-Options 和 CSRF 基线；如确需调整 `form-action`/跳转策略，只加入必要的官方 HTTPS 域名，不使用放宽到任意站点的配置。
- **Acceptance Criteria Addressed**: AC-7、AC-9
- **Test Requirements**:
  - `rule` TR-6.1: MockMvc/API 测试验证创建请求接受 provider 并透传，非法 provider 返回 400/409，旧请求不传 provider 仍成功。
  - `rule` TR-6.2: 在手机视口（如 390x844）通过浏览器验证渠道选择、发起支付、跳转/返回提示和刷新状态；无横向溢出、无未捕获 JavaScript 错误，CSRF 失败重试仍有效。
  - `rule` TR-6.3: 页面不根据 URL 参数或本地存储直接显示支付成功；最终状态只渲染服务端 `PaymentView.status`。
  - `rubric` TR-6.4: 手机端可用性；scale 1-5；anchors 1 = 无法选择或布局不可用；3 = 能完成但提示/布局粗糙；5 = 渠道清晰、状态明确、操作顺畅；threshold >= 4；evidence 为移动视口截图/DOM 与操作记录。

## Task 7: 文档、全量回归与交付边界核对
- **Status**: `pending`
- **Priority**: medium
- **Depends On**: Task 5、Task 6
- **Description**:
  - 更新 README 的渠道列表、环境变量、回调路径、H5 域名、商户平台准备、证书/公钥/APIv3 密钥配置、金额单位和启动示例。
  - 明确微信/抖音真实联调需要用户提供资料及公网 HTTPS；抖音无独立测试环境，小额正式交易风险需用户确认。
  - 执行 `mvn test` 全量回归和本地启动健康检查；记录测试总数、通过数及任何因环境无法执行的检查。
  - 检查 `.gitignore`、`git status` 和跟踪文件，确保没有真实私钥、证书、商户密文或 `.local/` 文件入库；不主动提交 Git commit，除非用户另行明确要求。
- **Acceptance Criteria Addressed**: AC-8
- **Test Requirements**:
  - `rule` TR-7.1: `mvn.cmd test` 退出码为 0，Surefire 汇总无失败/错误/跳过（环境性跳过必须显式说明并经审查确认），原有 46 项测试和新增测试均有报告。
  - `rule` TR-7.2: 使用 mock 配置打包启动后，`/ecommerce/api/product/list` 与 `/api/payment/channels` 可访问，订单页和支付结果页可加载。
  - `rule` TR-7.3: README 含真实联调前置条件与“未提供商户资料，因此未进行真实微信/抖音交易”的准确说明；`git status` 不出现 `.local/` 或真实密钥文件。
