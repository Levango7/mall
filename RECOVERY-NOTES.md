# 恢复说明

恢复日期：2026-12-05

## 当前位置

`F:\Agent\TRAE CN\workspace\e_business`

原位置：`F:\Program Files (x86)\trae_projects\e_business`（已不存在）。

## 来源与完整性

- `RECOVERY-MANIFEST.json` 记录了从 Trae 本地文件历史恢复的 37 个文件及其历史副本编号。
- 分享页 `https://share.traecontent.cn/share/4IE3XSIRXRG_BB` 中的原始绝对路径与本地历史一致，可确认指向同一项目。
- `schema.sql`、`data.sql` 未保留可恢复的本地历史副本，根据分享记录和 `init.sql` 重建，并非原文件的逐字副本。
- `pom.xml` 以较新的 H2 版本历史为基础，并统一为 Spring Boot 2.7.18、MyBatis Starter 2.3.2。
- 原项目的 Git 元数据、测试源码、`deploy/` 目录、README 和最终 jar 未在本机找到；本目录不是原项目的完整 Git 快照。

## 恢复过程中的最小修复

1. 将 `UserMapper.xml` 中的 `user` 表名改为 H2 可识别的 `"user"`。
2. 将 `OrderMapper.xml` 中的 MySQL 反引号表名改为 `"order"`。
3. 为订单 insert 增加 `useGeneratedKeys="true"`、`keyProperty="id"`、`keyColumn="id"`，使订单项能够取得订单主键。
4. 重建 H2 表结构和 8 条商品演示数据；购物车增加用户与商品唯一约束，订单号增加唯一约束。

## 已验证

- `mvn package -DskipTests` 成功。
- 使用 Java 17 启动 Spring Boot 2.7.18 成功；编译目标仍为 Java 8。
- 临时端口 18080 下，首页返回 HTTP 200，商品列表返回 8 条数据。
- 注册、登录、加入购物车、创建包含两个订单项的订单、查询订单列表和修改订单状态的 HTTP 冒烟请求成功。
- 验证使用 H2 内存数据库，应用停止后数据清空。

## 启动

```powershell
cd "F:\Agent\TRAE CN\workspace\e_business"
mvn spring-boot:run
```

访问：`http://localhost:8080/ecommerce/index.html`

也可以运行：

```powershell
java -jar target\e-commerce-1.0-SNAPSHOT.jar
```

## 尚未处理的问题

这次工作的目标是恢复并验证基本可运行性，没有完成全面安全和业务重构。当前仍存在：

- 密码明文存储，`/api/user/info` 返回密码字段。
- 订单、购物车接口缺少完整的归属校验，商品写接口缺少管理员授权。
- 订单金额和订单项价格仍由客户端提交，服务端没有重新计价和库存校验。
- 订单状态迁移缺少状态机约束。
- 页面使用 `innerHTML` 渲染未转义数据，存在 XSS 风险。
- 购物车到订单确认的 UI 流程尚未闭环，订单详情不返回订单项。

因此，本恢复版适合本地学习和继续开发，不应直接作为生产版本部署。
