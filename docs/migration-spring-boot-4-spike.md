# OfferDesk Spring Boot 4 迁移记录（已合并）

> 状态：**已合并到 main（merge commit `4427dd4`）**，CI 已完成 Docker 镜像构建与完整 Compose 栈冒烟。基线提交 `ca36384`。
> 目标：将 OfferDesk 后端从 Spring Boot 3.5.16 / Spring Framework 6.2.19 迁移到 Spring Boot 4 / Spring Framework 7，以清除 `backend/osv-scanner.toml` 中 3 个限期 OSV 例外。

## 迁移改动

### 1. 依赖版本

| 依赖 | 迁移前 | 迁移后 |
|---|---|---|
| Spring Boot parent | 3.5.16 | **4.0.10** |
| Spring Framework | 6.2.19 | **7.0.11**（已包含 3 个漏洞修复，>= 7.0.9） |
| MyBatis Spring Boot Starter | 3.0.5 | **4.1.0** |
| springdoc-openapi-starter-webmvc-api | 2.10.1 | **3.3.0** |
| OpenTelemetry | 1.69.0（手动覆盖） | **1.69.0**（Boot 4.0.10 默认 1.55.0 仍有 2 个 OSV 告警，继续显式覆盖） |
| Jackson 2 | 2.21.10（手动覆盖） | **2.21.8**（Boot 4 BOM 管理） |
| Tomcat | 10.1.63（手动覆盖） | **11.0.27**（Boot 4 BOM 管理） |
| Log4j / Commons Lang / Netty | 手动覆盖 | Boot 4.0.10 BOM 默认版本（OSV 已验证无告警） |

已移除 Spring Boot 3 的 Jackson / Tomcat / Netty / OpenTelemetry / Commons Lang / Log4j BOM 覆盖，仅保留：
- BouncyCastle `1.87`（Cloud OSS 传递依赖，Boot 未管理）；
- OpenTelemetry `1.69.0`（Boot 4.0.10 管理的 1.55.0 仍有 `GHSA-ccrj-gw8r-854m` / `GHSA-rcgg-9c38-7xpx`）。

删除 `backend/osv-scanner.toml`：3 个 Spring Framework 6.2.19 例外在 Spring Framework 7.0.11 中已修复，不再需要。

### 2. Jackson 2 / Jackson 3 兼容处理（关键风险点）

- Spring Boot 4 默认使用 **Jackson 3**（`tools.jackson`），而 OfferDesk 现有代码、DTO 注解和 ObjectMapper 注入大量使用 `com.fasterxml.jackson`（Jackson 2）。
- springdoc 3.3.0 仍传递引入 Jackson 3（`tools.jackson` + `spring-boot-jackson`），因此类路径会同时存在两套 Jackson。
- 处理方式：
  1. 从 `spring-boot-starter-web` 排除 `spring-boot-starter-jackson`（Jackson 3 starter）；
  2. 引入 `org.springframework.boot:spring-boot-jackson2`，提供 Jackson 2 自动配置（Bean 名 `jackson2ObjectMapper`，按类型注入 `com.fasterxml.jackson.databind.ObjectMapper` 正常）；
  3. `application.yml` 增加 `spring.http.converters.preferred-json-mapper: jackson2`，确保 MVC 使用 Jackson 2 转换器而不是 Jackson 3；
  4. `spring.jackson` 配置块改为 `spring.jackson2`（`SNAKE_CASE`、`non_null`、`UTC` 行为已通过测试验证）；
  5. 新增 `JacksonBoot4SmokeTest` 守卫：验证 Jackson 2 ObjectMapper 可注入、MVC 选择 Jackson 2 转换器配置、输出符合 `spring.jackson2` 的 snake_case / non_null 设置。

### 3. Boot 4 Starter 模块化补齐

- Boot 4 将 `RestClient.Builder` 自动配置拆出 web starter；`WeChatClient` 构造注入 `RestClient.Builder` 在完整 Compose 冒烟中暴露启动失败。
- 显式引入 `org.springframework.boot:spring-boot-restclient`（不引入 Jackson 3 starter）。

### 4. 代码与 CI 改动

- **无需修改任何 Java 业务代码**。全部 426 个既有测试在 Boot 4 下直接通过；新增 1 个 Jackson 兼容性守卫测试（spike 阶段共 427 个测试）。
- `deploy/backend.Dockerfile` 为 `dependency:go-offline` 与 `package` 增加最多 3 次重试与退避，缓解 CI Docker 构建时 Maven Central 偶发 429。
- `.github/workflows/ci.yml` 在 Compose 栈启动失败时打印 backend 日志，便于定位启动问题。

## 验证结果

| 检查 | 结果 |
|---|---|
| spike `mvn -B verify`（`backend/`） | **通过**：427 测试（426 既有 + 1 Jackson 守卫），本地 1 Testcontainers 跳过；`offerdesk-backend-0.1.0-SNAPSHOT.jar` 正常打包 |
| OSV 依赖扫描（按 `mvn dependency:list` 150 个 runtime 包查询 OSV API） | **0 个受影响包**，无需任何例外 |
| Jackson 行为守卫 | 通过（`{"first_name":"a"}`，null 字段省略） |
| 编译 | 通过，零业务代码改动 |
| GitHub Actions CI（spike 修复后 & 合并后 `4427dd4`） | **success**：backend tests、admin build、db-init smoke、Docker image build、完整 Compose 栈健康检查全部通过 |
| 合并后 main 全量验证（2026-12-17） | **通过**：522 测试（0 失败，本地 4 个 Testcontainers 跳过）；JaCoCo **70.0% instruction / 68.3% line / 56.6% branch** |
| 合并后 CI（`4427dd4`） | **success**（run `50023225403`；CD run `50023225623` 的 Deploy production 按 `ENABLEDEPLOY` 配置跳过） |

## 合并后状态与后续可选事项

1. **已合并**：`spike/spring-boot-4` 通过 merge commit `4427dd4` 合入 main；staging Compose 冒烟与 CI 均通过。
2. **Jackson 3 策略**：短期保留 Jackson 2 作为 MVC/业务 ObjectMapper；长期可评估将业务代码迁移到 Jackson 3（`tools.jackson`）并移除 `spring-boot-jackson2` 与双 Jackson，那将是独立重构。
3. **版本选择**：当前选择 Boot 4.0.10（同一 4.0 线最新补丁，改动面最小）；如后续升级 Boot 4.1.x，需重新核对 BOM、OpenTelemetry、springdoc 3.3.0 与测试。
4. **Actuator / 配置兼容**：CI 完整 Compose 冒烟已覆盖真实启动与 `/api/v1/health/ready`；新增 `OfferDeskApplicationContextIntegrationTest` 在真实 MySQL/Redis 上启动完整 Spring Boot 4 上下文，守卫生产安全默认值（mock-login/captcha debug/springdoc 关闭）、Jackson 2 配置与 readiness。
5. **安全扫描**：3 个 OSV 例外已删除，`backend/osv-scanner.toml` 不再存在；手动触发 Security 工作流（OSV + npm audit）通过，无需豁免。

## 结论

- 迁移**代码层面可行且成本可控**：仅 POM、`application.yml`、一个兼容性守卫测试与 Dockerfile/CI 小改动；
- 合并后启动、数据库初始化、Docker 构建与完整 Compose 冒烟均通过；
- 3 个 OSV 例外已清除，安全扫描无需豁免即可保持全绿。
