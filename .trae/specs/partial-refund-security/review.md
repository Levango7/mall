# 部分退款扩展与安全加固 - Independent Review

- [x] CP-R1: 部分退款金额校验、累计额度与并发安全
  - **Type**: `rule`
  - **Covers**: AC-1, AC-3, TR-1.1, TR-1.2
  - **Evidence**: R3 pass。V4 仅允许一笔 0/1 在途退款；支付单/订单行锁与额度汇总；超额、非法金额及并发申请测试通过。

- [x] CP-R2: 多次退款状态、库存、幂等与渠道异常补偿
  - **Type**: `rule`
  - **Covers**: AC-2, AC-4, TR-2.1, TR-2.2, TR-2.3
  - **Evidence**: R3 pass。部分退款保持订单/支付单状态，累计满额仅回补一次；并发审批仅一次渠道调用，并发查单仅一次成功迁移；fund_change=Y 才成功，未知错误默认保持退款中，金额不一致不落成功。

- [x] CP-R3: 权限、订单操作与前端退款体验
  - **Type**: `rule`
  - **Covers**: AC-5, TR-3.1
  - **Evidence**: R3 pass。归属/管理员校验、在途阻塞、部分成功后恢复操作均有测试；浏览器实际登录并查看两笔退款、剩余额度与已退款状态，无控制台错误。

- [x] CP-U1: 退款交互清晰度
  - **Type**: `rubric`
  - **Covers**: AC-5, AC-8, TR-3.2
  - **Scale**: 1-5
  - **Anchors**: 1 = 无法完成多笔退款；3 = 可操作但状态不清；5 = 金额/剩余额度/每笔状态与审批操作清晰
  - **Pass Threshold**: >= 4
  - **Evidence**: R3 4/5 pass。金额输入、剩余可退、逐笔状态和审批/查单入口完整；原生 prompt 交互较朴素。

- [x] CP-R4: CSRF、会话固定、支付回调边界
  - **Type**: `rule`
  - **Covers**: AC-6, TR-4.1, TR-4.2, TR-4.3
  - **Evidence**: R3 pass。不安全 API（含登录/注册）强制 Session Token，notify 排除但仍验签；登录后旧 Session 失效并轮换 Token；真实 HTTP 无 Token 注册返回 403。

- [x] CP-R5: 安全头、错误收敛、登录限流与密码策略
  - **Type**: `rule`
  - **Covers**: AC-7, TR-5.1
  - **Evidence**: R3 pass。安全头与错误体测试通过；原子登录计数及并发阈值测试通过；注册前后端均要求至少 8 位。

- [x] CP-U2: 全量回归与交付可维护性
  - **Type**: `rubric`
  - **Covers**: AC-8, TR-5.2, TR-5.3
  - **Scale**: 1-5
  - **Anchors**: 1 = 原流程明显破坏或测试不可重复；3 = 主要流程可用但文档/测试有明显缺口；5 = 全部测试通过、迁移可重复、文档与实现一致、资金逻辑清晰
  - **Pass Threshold**: >= 4
  - **Evidence**: R3 4/5 pass。46 项测试全绿、打包和真实 HTTP/浏览器冒烟通过，README 与迁移说明一致；未做真实支付宝沙箱验证，审批与 sync 竞争可后续补测。

## Review History

### Review R1
- **Result**: `fail`
- **Evidence**:
  - CP-R1 pass；CP-R3 pass；CP-R4 pass；CP-U1 4/5 pass。
  - CP-R2 fail：支付宝仅凭 `code=10000` 判退款成功，未校验 `fund_change=Y`，SYSTEM_ERROR 也被当作明确失败；可能错误落账或释放额度。
  - AC-3 缺少并发审批/重复同步的自动化证据。
  - CP-R5 fail：登录预检与失败计数非原子，并发请求可绕过阈值；注册页仍提示至少 6 位。
  - CP-U2 3/5，未达到阈值：关键资金幂等证据不足。
- **Findings**:
  - I-1 actionable high：AlipayPaymentGateway/RefundServiceImpl 渠道结果误判，对应 AC-2/AC-4。
  - I-2 actionable medium：缺少并发审批、审批与同步竞争、重复同步测试，对应 AC-3/NFR-7。
  - I-3 actionable medium：LoginAttemptService 检查与计数非原子，对应 AC-7。
  - I-4 actionable low：register.html 密码最小长度与后端不一致，对应 AC-7。
  - advisory：登录计数 Map 无过期清理/容量上限。

### Review R2
- **Result**: `fail`
- **Evidence**:
  - CP-R1/R3/R4/R5 pass；CP-U1 4/5 pass。
  - R2-1（high）：I-1 未完全覆盖未知错误码，`aop.unknow-error`、限流等仍被误判为明确失败并释放额度。
  - R2-2（medium）：缺少审批与 sync 竞争、两个并发 sync 的幂等证据。
  - advisory：容量超限时按 CHM 迭代序淘汰可能移除锁定项。
- **Remediation**:
  - 已改为仅明确业务拒绝码（交易不存在、交易状态错误、金额不等、参数错误、原因过长）返回 FAILED，其余非成功响应及 fund_change 未确认均 UNKNOWN；补测上述错误码。
  - 新增 `concurrentSyncQueriesDoNotRestoreStockTwice`，并断言并发审批另一方为 BusinessException。
  - 登录计数容量满时对新身份 fail-closed，不再淘汰现有锁定项。

### Review R3
- **Result**: `pass`
- **Evidence**:
  - 独立审查者复核实际代码并运行全量测试：46 项，0 失败/错误，BUILD SUCCESS。
  - CP-R1～R5 全部 pass；CP-U1=4/5、CP-U2=4/5，均达到阈值；无新的 actionable finding。
  - I-5/I-6 已解决，I-7 advisory 已通过容量 fail-closed 加固。
- **Advisories**:
  - 登录限流为单机内存实现，大量不同用户名可占满 10,000 个 key，导致同 IP 新身份被 429；多实例/公网部署应改用 Redis 或网关限流并设计容量策略。
  - 未进行真实支付宝沙箱验证；审批与 sync 同时竞争尚无专项测试，建议后续补充。
