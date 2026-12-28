# OfferDesk

[![CI](https://github.com/daipai001/offerdesk/actions/workflows/ci.yml/badge.svg)](https://github.com/daipai001/offerdesk/actions/workflows/ci.yml)
[![License: MIT](https://img.shields.io/badge/License-MIT-yellow.svg)](LICENSE)

> An AI-assisted job-search workspace for WeChat mini-program users: turn raw JDs into structured requirements, evidence-backed match reports, tailored resumes, and a tracked application pipeline.

**Live:** https://myhyw.asia · **Admin console:** protected deployment, demo access on request.

## Architecture

```mermaid
flowchart LR
  MP[WeChat Mini Program] --> GW[Nginx / HTTPS]
  AD[Vue 3 Admin Web] --> GW
  GW --> API[Spring Boot 4 API<br/>Java 21]
  API --> DB[(MySQL 8)]
  API --> RD[(Redis)]
  API --> FS[(Local / OSS storage)]
  API --> AI[DeepSeek / Vision APIs]
  API --> JOBS[Async jobs<br/>parse · match · export · backup]
```

![OfferDesk architecture](docs/showcase/assets/offerdesk-architecture.png)

<sub>PNG fallback for platforms that do not render Mermaid. Vector source: [`offerdesk-architecture.svg`](docs/showcase/assets/offerdesk-architecture.svg).</sub>

## English overview

OfferDesk is a production-deployed job-search workspace. It covers the full loop from job capture and JD parsing to resume versions, match reports, application tracking, interview notes, career direction, and data export/deletion. The admin console adds RBAC, audit logs, rule publishing, user operations, data requests, and AI budget controls.

- **User app:** native WeChat mini program (18 pages)
- **Admin app:** Vue 3 + Vite + Element Plus (11 views)
- **Backend:** Spring Boot 4.0.10 (Spring Framework 7.0.11), Java 21, MyBatis, MySQL 8, Redis
- **AI:** DeepSeek-compatible chat API, consent gate, budget/usage accounting, rule fallback
- **Delivery:** Docker Compose, GitHub Actions CI/CD, versioned SQL migrations, daily encrypted backups
- **Quality:** 522 backend tests (including real MySQL/Redis Testcontainers integration tests and full Spring Boot 4 context smoke), user/admin API regression suites, admin UI walkthrough, 70.0% instruction / 68.3% line coverage (JaCoCo report in CI)
- **Data rights:** scoped export, deletion cooling period, self-cancel, AI consent

Quick start:

```bash
cp .env.example .env
docker compose up -d --build
```

See [`docs/architecture.md`](docs/architecture.md) and [`docs/deployment.md`](docs/deployment.md) for details. Licensed under the [MIT License](LICENSE).

### Showcase

- [Case study](docs/showcase/case-study.md) — problem framing, key engineering decisions, trade-offs, and next steps.
- [Measured metrics](docs/showcase/metrics.md) — tests, coverage, security posture, backup/ops facts, and honest limitations.
- [Public showcase plan](docs/showcase/README.md) — redaction rules, demo-data guidance, and publishing checklist.

<p>
  <img src="docs/showcase/assets/offerdesk-today.png" width="240" alt="Today tasks" />
  <img src="docs/showcase/assets/offerdesk-jobs.png" width="240" alt="Job library" />
  <img src="docs/showcase/assets/offerdesk-match-report.png" width="240" alt="Match report" />
</p>

> Screenshots come from the synthetic prototype dataset in `docs/prototype/png-app/`; no production user data is included. Public demo access is on request.

---

## 中文文档

OfferDesk 求职投递作战台：Spring Boot 4 + MySQL 8 + Redis 后端，微信小程序用户端 + Vue 3 运营管理后台。

## 目录

> 后端详细结构与新增模块规范见 [`docs/architecture.md`](docs/architecture.md)。

- `backend/`：Java 21 / Spring Boot 后端。`com.offerdesk` 按“端 → 业务模块 → 三层 + domain”组织：
  - `common/`：两端共用基础设施（统一响应、异常、分页、限流、存储、请求上下文、AI 客户端、微信客户端、系统设置、跨模块观测 Mapper）
  - `config/`：应用级配置（`OpenApiConfig` 声明两份契约的 group）
  - `module/user/`：用户端，按业务模块拆分：
    - `auth/`：微信登录、JWT、用户协议版本
    - `ai/`：统一 AI 准入、用量预算、用户授权
    - `account/`：账号、资料、隐私授权、注销清理（微信 step-up 二次认证 + 文件清理 outbox）
    - `job/`：岗位录入、JD 解析、链接/截图导入、要求项与能力抽取
    - `resume/`：简历、版本、导入、优化
    - `application/`：投递、面试、复盘
    - `match/`：匹配评分、报告、AI 解读
    - `career/`：职业方向、公共岗位市场、推荐
    - `capability/`：用户能力画像与覆盖项
    - `task/`：跟办任务、提醒
    - `export/`、`notification/`、`stats/`、`storage/`：导出、订阅消息、统计、文件生命周期
    - 每个模块固定为 `controller / service（接口） / service/impl（实现） / mapper / domain(entity|dto|vo)`；模块专属的 `config/support/scheduler/event` 放在模块内
  - `module/admin/`：管理端，按业务模块拆分：
    - `auth/`、`admins/`、`users/`、`settings/`、`rules/`、`matches/`、`parses/`、`career/`、`overview/`、`audit/`、`requests/`
    - 同样使用 `controller / service（接口） / service/impl（实现） / mapper / domain(实体/DTO/VO)`
  - 两端共用同一个 Spring 容器与数据源，靠包边界、路径前缀（`/api/v1/**` vs `/admin/**`）和独立令牌隔离，不拆服务
  - 数据库不使用物理外键；归属关系由应用层校验，发布后用 `docs/sql/check-orphans.sql` 巡检
- `frontend/`：前端工程总目录，两端前端平级放在这里
  - `frontend/user-xcx/`：原生微信小程序（用户端）
  - `frontend/admin-web/`：Vue 3 + Vite 运营管理后台（桌面端）
- `docs/`：产品、接口、数据库与原型资料
- `docs/migrations/`：可增量执行的数据库迁移
- `docs/migrations/manual/`：不参与自动迁移的一次性脚本（如第一个管理员账号的初始化）
- `docs/contracts/`：接口契约快照（由 `docs/tools/export-api-contract.ps1` 从 `/v3/api-docs/user` 与 `/v3/api-docs/admin` 两个 group 生成）
- `docs/tools/`：文档与契约工具链（契约导出、接口文档自动生成、Word 正文对照与定点修订、操作手册按内容源重建）
- `docs/planned/`：规划与设计稿（管理端契约 1.9.5、规则快照与管理员写接口设计稿）
- `deploy/`：Dockerfile、Docker Compose 辅助脚本、Nginx 配置、数据库初始化和服务器发布脚本

## 环境要求

- JDK 21
- Maven 3.9+
- MySQL 8.0.16+
- Redis 6+
- 微信开发者工具（前端）

## Docker 一键启动

适合把项目整体交给别人本地运行，或部署到一台演示机。需要 Docker Desktop / Docker Engine + Compose v2。

Windows PowerShell：

```powershell
.\deploy\docker-up.ps1
```

如果提示「禁止运行脚本」，先在当前窗口执行 `Set-ExecutionPolicy -Scope Process Bypass`。

Linux / macOS：

```bash
bash deploy/docker-up.sh
```

脚本会自动生成 `.env`（随机 MySQL 密码、JWT 密钥），然后执行 `docker compose up -d --build`。启动后：

- 管理端：<http://localhost:8081>
- 后端 API：<http://localhost:8080>
- 健康检查：<http://localhost:8080/api/v1/health>

MySQL 默认只映射到本机 `127.0.0.1:13306`，避免和本机已有的 3306 冲突；端口可在 `.env` 中调整。

头像、简历原文和导出文件默认存在 `offerdesk-data` 卷；需要换成阿里云 OSS 时，在 `.env` 设置 `STORAGE_TYPE=oss` 和 `OSS_*`，配置见 `docs/deployment.md` 的文件存储章节。

`db-init` 容器会自动建库、执行基础 schema 和全部增量迁移；迁移失败时后端不会启动。首次启动后还没有管理员账号，按 `docs/deployment.md` 的 Docker 章节执行一次 bootstrap SQL。

手动启动、常用命令和首次管理员步骤见 `docs/deployment.md`。

## 本地启动

### 1. 数据库

新数据库可以一键初始化（Windows PowerShell）：

```powershell
.\deploy\init-db.ps1 -Mysql 'C:\Program Files\MySQL\MySQL Server 8.4\bin\mysql.exe' -Password '你的root密码'
```

如果提示「禁止运行脚本」，先在当前窗口执行 `Set-ExecutionPolicy -Scope Process Bypass`。

Linux / macOS：

```bash
MYSQL_ROOT_PASSWORD='你的root密码' MYSQL_HOST=127.0.0.1 SCHEMA_DIR=docs bash deploy/init-db.sh
```

脚本会建库、执行基础 schema，并按 `schema_migrations` 补跑全部增量迁移，可重复执行。新库会自动灌入职业方向/能力基线，已有库不会重复覆盖；不需要时 PowerShell 加 `-SkipCareerSeed`，bash 设置 `SEED_CAREER=false`。迁移完成后脚本会校验物理外键数量必须为 0；基础 schema 是历史文件，最终结构以迁移链为准。发布后可用 `docs/sql/check-orphans.sql` 巡检应用层归属关系。

也可以手工依次执行：

```powershell
# 如果 mysql 不在 PATH，先指定完整路径
$mysql = 'C:\Program Files\MySQL\MySQL Server 8.4\bin\mysql.exe'

& $mysql -uroot -p -e "CREATE DATABASE IF NOT EXISTS offerdesk CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci"
Get-Content -Raw 'docs/schema-v1.8(1).sql' | & $mysql -uroot -p --default-character-set=utf8mb4 offerdesk
Get-Content -Raw 'docs/schema-v1.9-admin.sql' | & $mysql -uroot -p --default-character-set=utf8mb4 offerdesk
cd backend
./scripts/migrate.ps1 -Mysql $mysql
```

已有数据库先备份。只有在确认现有库已经手工执行过全部增量迁移时，才用 `-Baseline` 登记；否则直接执行 `migrate.ps1`，让它按 `schema_migrations` 补跑未执行的迁移：

```powershell
cd backend
./scripts/migrate.ps1 -Mysql $mysql
# 仅在旧库已人工补齐所有增量时使用：
# ./scripts/migrate.ps1 -Baseline
```

迁移规则见 `docs/migrations/README.md`。不要执行 `docs/backups/` 下的 mysqldump 文件。

### 2. 本地配置

```powershell
cd backend
Copy-Item config/application-local.example.yml config/application-local.yml
```

填写数据库、Redis、微信和 AI 配置。`config/application-local.yml` 已被 `.gitignore` 忽略，也不会被打进 jar。

`offerdesk.jwt.secret` 必须至少 32 字节；`mock-login` 只允许在 `local/dev/test` profile 下开启。

启动：

```powershell
mvn spring-boot:run -Dspring-boot.run.profiles=local
```

或：

```powershell
mvn clean package
java -jar target/offerdesk-backend-0.1.0-SNAPSHOT.jar --spring.profiles.active=local
```

健康检查：`http://127.0.0.1:8080/api/v1/health`  
接口契约：`docs/contracts/`（本地导出用 `docs/tools/export-api-contract.ps1`；默认不启动 Swagger UI）

> **启动踩坑**：如果控制台代码页不是 936（例如被切成 UTF-8/65001），Java 进程会收不到中文路径参数，
> `mvn spring-boot:run` 会报 `ClassNotFoundException: com.offerdesk.OfferDeskApplication`（不是因为类没编译出来）。
> 两种解法：把控制台切回 GBK，或者绕过 Maven 的 fork 进程直接用 `java -cp` 启动：
>
> ```powershell
> [Console]::OutputEncoding = [System.Text.Encoding]::GetEncoding(936)
> $OutputEncoding = [System.Text.Encoding]::GetEncoding(936)
> mvn dependency:build-classpath "-Dmdep.outputFile=$env:TEMP\od_cp.txt"
> $deps = (Get-Content "$env:TEMP\od_cp.txt" -Raw).Trim()
> java -cp "target\classes;$deps" com.offerdesk.OfferDeskApplication --spring.profiles.active=local
> ```

### 3. 前端

用微信开发者工具打开 `frontend/user-xcx/` 目录，修改 `frontend/user-xcx/config/index.js` 中的地址：

- 开发环境默认使用局域网地址，也可以通过本地缓存覆盖：
  `wx.setStorageSync('offerdesk.apiBaseUrl', 'http://192.168.x.x:8080/api/v1')`
- 体验版/正式版必须替换成已配置的 HTTPS 合法域名。
- 共享的 `project.config.json` 已开启域名校验；本地 HTTP 联调可在被忽略的 `project.private.config.json` 中临时关闭 `urlCheck`，发布前请按微信要求配置 request/upload/download 合法域名。

### 4. 管理端后台

管理端与用户端是**两套账号体系**：管理员存在 `admin_users`，不复用 `users`；令牌用独立密钥签发（`offerdesk.admin.jwt.secret`），路径前缀是 `/admin/**`。用户端令牌打不进管理端，管理端令牌也打不进 `/api/v1/**`。

**先初始化第一个管理员**（一次性，不参与自动迁移）：

```powershell
Copy-Item 'docs/migrations/manual/2026-10-27-admin-bootstrap.example.sql' `
  'docs/migrations/manual/2026-10-27-admin-bootstrap.sql'
# 编辑临时文件：换成自己的管理员邮箱、显示名和 BCrypt 口令哈希
Get-Content -Raw 'docs/migrations/manual/2026-10-27-admin-bootstrap.sql' |
  & $mysql -uroot -p --default-character-set=utf8mb4 offerdesk
```

初始账号和口令由你在本地生成；仓库只保留 `.example.sql` 模板，不提交真实口令或哈希。**登录后请立刻修改口令**，生产环境不要使用本地初始账号。

**启动管理端前端**：

```powershell
cd frontend/admin-web
npm install
npm run dev
```

打开 `http://localhost:5173`。接口地址默认指向 `http://127.0.0.1:8080`，部署时用 `VITE_API_BASE_URL` 覆盖。

两份接口契约分开看：

- 用户端：`http://127.0.0.1:8080/v3/api-docs/user`
- 管理端：`http://127.0.0.1:8080/v3/api-docs/admin`

## 匹配引擎

岗位匹配报告不是简单文本包含，而是“能力字典 + 可配置规则”：

- `backend/src/main/java/com/offerdesk/module/user/match/service/impl/MatchServiceImpl.java`
  - 负责城市、学历、经验、语言、薪资、岗位族、职级等硬门槛/偏好门槛
  - 负责覆盖率、门槛分、封顶分和最终分数
- `backend/src/main/java/com/offerdesk/module/user/match/support/CapabilityMatchEngine.java`
  - 把 JD 要求项和简历证据都映射到 `capability_taxonomy`
  - 只比较能力交集，不再用写死的关键词表
  - 支持 `Java` 与 `JavaScript` 的边界、`K8s/Kubernetes` 等别名、`至少一门语言（Java/Python）` 的 OR 语义
- 能力/别名数据：`capability_taxonomy`、`capability_aliases`，可在管理端岗位能力库维护；初始补充见 `docs/migrations/manual/seed-match-aliases.sql`
- 评分参数：`offerdesk.match.*`（或 `MATCH_*` 环境变量），包括覆盖/门槛权重、MET 阈值、PARTIAL 折算、封顶分、软性要求权重
- 报告会保存 `engine_version` 和 `capability_alias_version`，便于回溯当时使用的规则和能力字典

当前仍是可解释的规则引擎，不是语义向量或大模型打分。同义词、否定表达、长句拆解仍需要持续补别名；学历/语言/年限等硬门槛仍按确定性规则处理。后续如果要做语义匹配，应先用一批真实 JD/简历做离线评测，再引入 embedding 召回或模型重排，不能直接让 AI 改最终分数。

## 生产配置

不要把生产密钥写进仓库。使用环境变量（参考根目录 `.env.example`），至少设置：

- `JWT_SECRET`（每个环境不同，至少 32 字节）
- `ADMIN_JWT_SECRET`（管理端专用，**必须与 `JWT_SECRET` 不同**，否则后端启动直接失败）
- `ADMIN_CAPTCHA_DEBUG_CODE=false`（生产必须关闭；打开后验证码接口会直接回传答案）
- `DB_URL`、`DB_USERNAME`、`DB_PASSWORD`
- `REDIS_HOST`、`REDIS_PORT`、`REDIS_PASSWORD`
- `WECHAT_APP_ID`、`WECHAT_APP_SECRET`
- `WECHAT_MOCK_LOGIN=false`
- `CORS_ALLOWED_ORIGINS`（浏览器跨域来源，逗号分隔，支持 `https://*.example.com`；生产只填实际域名，不要用 `*`）
- `AI_API_KEY`、`AI_VISION_API_KEY`（按需；AI 默认开启，缺少密钥时自动走规则引擎）
- `STORAGE_TYPE=local|oss`：默认本地磁盘；使用阿里云 OSS 时再填 `OSS_ENDPOINT`、`OSS_BUCKET`、`OSS_ACCESS_KEY_ID`、`OSS_ACCESS_KEY_SECRET`（可选 `OSS_PUBLIC_BASE_URL`）

注意：

- `application-local.yml` 是本地文件，不要提交；如果密钥曾经出现在共享目录或构建产物中，请立即轮换。
- 新部署环境如需复用当前模型密钥，把本地 `backend/config/application-local.yml` 里的 `offerdesk.ai.api-key` 配置到目标环境的 `AI_API_KEY`，不要把真实密钥写进仓库。
- `mvn package` 已排除 `application-local.yml`，不要把旧 `target` 目录直接分发。
- 打包交付时还要排除 `.env`、`backend/config/application-local.yml`、`backend/target/`、`frontend/admin-web/node_modules/`：这些文件可能含真实数据库/OSS/微信密钥或构建产物。
- 生产必须使用 HTTPS，并在微信后台配置合法域名。

### 文件存储

默认 `STORAGE_TYPE=local`：头像、简历原文、导出文件分别落在 `AVATAR_DIR`、`RESUME_DIR`、`EXPORT_DIR`，Docker 部署时统一放在 `offerdesk-data` 卷里。

- 头像：`avatars/`，需要公共读，前端直接通过 URL 展示；
- 简历原文：`resumes/`，私有，保留 7 天后清理；
- 导出文件：`exports/`，私有，保留 24 小时后清理；
- 岗位截图：只送视觉模型 OCR，不落盘、不进 OSS。

要换成阿里云 OSS：

1. 创建 Bucket，建议与后端同地域；
2. 配置 `STORAGE_TYPE=oss`、`OSS_ENDPOINT`、`OSS_BUCKET`、`OSS_ACCESS_KEY_ID`、`OSS_ACCESS_KEY_SECRET`；
3. 头像对象会按公共读上传到 `avatars/` 前缀；`resumes/`、`exports/` 保持私有，只由后端流式下载；
4. 可选设置 `OSS_PUBLIC_BASE_URL` 为 CDN/自定义域名，留空则使用 `bucket.endpoint`；
5. RAM 账号只授予目标 Bucket 的 `PutObject`、`GetObject`、`DeleteObject`、`ListObjects` 权限，不要使用主账号 AK。

已有本地文件不会自动搬移；头像仍可通过本地 `/media/avatars/**` 访问，简历原文和导出文件会按原有 7 天 / 24 小时策略自然过期。需要保留历史文件时，先迁移对象再切换 `STORAGE_TYPE`。

### 上线步骤

```powershell
# 1. 构建（测试单独在 CI / 发布前跑）
cd backend
mvn clean package

# 2. 数据库迁移（新库先执行 schema-v1.8(1).sql 与 schema-v1.9-admin.sql）
./scripts/migrate.ps1 -Mysql 'C:\Program Files\MySQL\MySQL Server 8.4\bin\mysql.exe'

# 3. 用环境变量启动（示例，实际按部署平台注入）
java -jar target/offerdesk-backend-0.1.0-SNAPSHOT.jar

# 4. 初始化第一个管理员：改邮箱与 BCrypt 哈希后执行
#    docs/migrations/manual/2026-10-27-admin-bootstrap.sql

# 5. 管理端静态文件：VITE_API_BASE_URL 指到同域地址后构建，产物交给 Nginx
cd ../frontend/admin-web
npm ci
$env:VITE_API_BASE_URL = 'https://admin.example.com'
npm run build
```

管理端推荐**同域反向代理**（前端与 `/admin/**` 同一域名），这样不依赖 CORS：

```nginx
server {
    listen 443 ssl;
    server_name admin.example.com;
    root /srv/offerdesk/admin-web;
    location / { try_files $uri $uri/ /index.html; }
    location /admin/ {
        proxy_pass http://127.0.0.1:8080;
        proxy_set_header Host $host;
        proxy_set_header X-Real-IP $remote_addr;
    }
}
```

跨域部署时通过 `CORS_ALLOWED_ORIGINS` 注入实际前端域名（逗号分隔，支持 `https://*.example.com`），不用改 Java 代码；默认只放行本机开发地址。

上线前检查：

- [ ] `ADMIN_JWT_SECRET` 与 `JWT_SECRET` 不同，且都不是示例值
- [ ] `ADMIN_CAPTCHA_DEBUG_CODE=false`、`WECHAT_MOCK_LOGIN=false`
- [ ] `FORWARD_HEADERS_STRATEGY=native`，Nginx 使用 `X-Forwarded-For $remote_addr`
- [ ] `DB_BACKUP_ENCRYPTION_ENABLED=true`，并配置独立的 `BACKUP_ENCRYPTION_KEY`
- [ ] 生产 `SPRINGDOC_ENABLED=false`；负载均衡使用 `/api/v1/health/ready`
- [ ] 备份使用专用 MySQL 账号并开启 TLS，不使用 root
- [ ] `CORS_ALLOWED_ORIGINS` 只包含实际前端域名，不使用 `*`
- [ ] 数据库使用独立账号（非 root），并限制来源 IP
- [ ] HTTPS 证书有效，管理端只同域反代
- [ ] 管理员初始口令已修改，本地初始化脚本已删除
- [ ] 备份：MySQL 每日全量 + 数据目录（`AVATAR_DIR` / `EXPORT_DIR` / `RESUME_DIR`）随文件系统备份；使用 OSS 时改为 Bucket 版本控制/跨区域复制；Redis 只存验证码、限流计数与微信 access_token，可丢
- [ ] 使用 OSS 时：`avatars/` 允许公共读，`resumes/`、`exports/` 保持私有；RAM 账号只授予目标 Bucket 的最小权限
- [ ] 恢复演练：至少验证一次「备份恢复到空库 + 健康检查通过」
- [ ] 验证码用 JDK AWT 绘制：Alpine 等精简镜像需安装 `fontconfig` 与 `ttf-dejavu`，否则登录页验证码无法渲染

### 密钥轮换

- **JWT**：修改 `offerdesk.jwt.secret`（或 `JWT_SECRET`）为新的随机值并重启；旧 token 会立即失效，用户需要重新登录。
- **管理端 JWT**：修改 `offerdesk.admin.jwt.secret`（或 `ADMIN_JWT_SECRET`）并重启。管理端是 access 2 小时 + refresh 30 天，refresh 哈希存在 `admin_sessions`；改密钥只让旧 access 立即失效，旧 refresh 仍可能换新 access。需要立即吊销时，禁用/重置该管理员或清理对应 `admin_sessions`。
- **DeepSeek / OpenCode / 其他模型**：在对应平台控制台创建新 key、删除旧 key，然后更新 `AI_API_KEY` / `AI_VISION_API_KEY` 或本地配置。
- **微信 AppSecret**：在小程序后台「开发管理 → 开发设置」重置 AppSecret，更新 `WECHAT_APP_SECRET` 后重启后端。
- **数据库密码**：修改数据库账号密码后同步更新 `DB_PASSWORD`；不要继续使用 root 账号运行生产服务。

第三方平台的密钥只能在对应平台后台重置，本仓库代码无法代替你完成这一步。

## 测试

```powershell
cd backend
mvn test
```

当前测试覆盖游标编解码、脱敏、JWT 轮换、限流、岗位族映射（含规则表补充）、异步导出任务、多简历版本快照、批量删除、导入目标绑定、截止提醒保护、系统开关读取、解析自动重试调度、订阅消息开关短路、保留策略清理、规则快照校验、管理员账号护栏、管理端会话轮换与 TOTP（RFC 6238 向量）。新增业务逻辑时请补充对应测试。

### 小程序前端集成测试

前置：后端已在 8080 运行，测试账号 user 58 有简历和岗位数据；微信开发者工具已打开 `frontend/user-xcx`。默认接口地址和账号可通过 `OFFERDESK_API_BASE_URL`、`OFFERDESK_TEST_USER_ID`、`OFFERDESK_TEST_JOB_ID` 覆盖。

```powershell
cd frontend/user-xcx
npm install
npm run automation:start   # 启动 cli auto，端口 9420
npm run test:integration   # miniprogram-automator + node:test
```

覆盖：我的能力页与版本切换、快捷删除确认（只取消）、岗位详情的解析来源与要求项、已完成任务只读详情、AI 使用说明入口。测试数据、环境变量与排障说明见 `frontend/user-xcx/tests/integration/README.md`。

## CI / CD

GitHub Actions 已配置：

- `.github/workflows/ci.yml`：后端测试与打包、管理端测试/生产依赖审计/构建、数据库初始化冒烟、Docker 镜像构建、小程序 JS 语法检查；自托管 runner 可用时还会跑真实小程序回归；
- `.github/workflows/security.yml`：每周 OSV-Scanner（Maven 依赖，无需豁免例外）与 npm 生产依赖审计；`.github/dependabot.yml` 每周检查 Maven/npm/Actions 更新；
- `.github/workflows/cd.yml`：在测试通过后打包 release，通过 SSH 部署到生产服务器，自动执行未应用的数据库迁移、切换 release 软链、重启后端、reload Nginx，并支持健康检查和失败回滚。

生产部署前请按 [`docs/deployment.md`](docs/deployment.md) 配置 GitHub Secrets / Variables（`DEPLOY_ENABLED`、`DEPLOY_HOST`、`DEPLOY_USER`、`DEPLOY_SSH_KEY`、目录与服务名等）以及服务器的 systemd / Nginx 模板。

## 数据导出

导出改为异步任务：

1. `POST /api/v1/exports` 立即返回 `RUNNING` 任务；
2. 前端轮询 `GET /api/v1/exports/{id}`；
3. 状态变为 `DONE` 后 `download_url` 才可用。

导出使用独立线程池，避免占用 Web 请求线程；超过 2 小时仍停留在 `RUNNING` 的任务会被定时清理为 `FAILED`。

## 当前范围

用户端：后端与小程序已实现，当前契约以 `/v3/api-docs/user` 为准。

管理端：数据库（`schema-v1.9-admin.sql`）、后端（`com.offerdesk.module.admin`）与前端（`frontend/admin-web/`）已实现，
覆盖认证、总览、用户与账号状态、解析任务、匹配质量、规则版本与发布（草稿行级编辑 + CSV 导入导出）、审计、数据工单、系统设置、管理员与角色。
规划契约 `docs/planned/openapi-admin-v1.9.yaml`（1.9.5）已全部实现（含 refresh / logout、会话即时吊销、图形验证码、MFA 接口与规则草稿编辑）。
管理端会话：access 2 小时、refresh 30 天且每次刷新轮换；退出登录吊销当前会话，禁用账号 / 重置口令 / 删除账号吊销该管理员全部会话。

管理端登录增加图形验证码：先 `GET /admin/auth/captcha` 取 4 位 PNG（data URL），登录时回传 `captcha_id` + `captcha_code`；
验证码 2 分钟有效、一次作废、不区分大小写。同一来源每分钟最多 10 次登录尝试。
本地联调可用 `offerdesk.admin.captcha.debug-code=true` 让接口一并返回答案（自动化验证用），生产必须保持 false。

MFA（TOTP 动态码，不接短信网关）已前后端完整接入，入口在「系统设置 → 我的账号安全」：

- 口令通过后若账号已绑定 MFA，不建会话、不发令牌，只返回 5 分钟的 `mfa_ticket`，第二步校验 6 位码后才签发令牌；票据验证成功后立即作废（jti 记录在 Redis），不能重放；
- 「我的账号安全」可生成密钥并绑定 Authenticator；关闭 MFA 需要再次输入口令，并会吊销全部管理端会话；管理员重置入口仍为 `/admin/admins/{id}/mfa/reset`；
- 动态码错误计入登录失败次数（5 次锁 15 分钟）；密钥用管理端 JWT 密钥派生的 AES-GCM 密钥加密后存 `admin_users.mfa_secret_ref`，轮换 `offerdesk.admin.jwt.secret` 会让已有绑定解不开，需先重置 MFA 再重新绑定；
- 未绑定 MFA 的管理员仍可登录和查看只读页面，但 `admin.manage`、`settings.update`、`rule.publish/rollback/write`、`request.process`、`user.status/delete/export` 等高危操作会被后端拒绝，需先到「我的账号安全」绑定。

计划内的管理端功能已全部实现。

管理端「系统设置」的五个开关都已接入运行时：

| 开关 | 关闭后的行为 |
| --- | --- |
| `externalParse` | 所有解析强制走规则引擎 |
| `purgeJob` | 注销到期清理与过期日志清理都跳过（日志保留天数取「保留策略」） |
| `wechatPush` | 停止发送微信订阅消息，站内待办照常生成 |
| `autoRetry` | 停止自动重试失败解析（每 10 分钟一批、最多 3 次），只保留管理端手动重试 |
| `manualReview` | 新匹配报告直接标记 REVIEWED，不再进入管理端待复核队列 |

数据库备份：每天 03:20 自动执行逻辑备份（Docker 内 `mysqldump`），
默认 AES-GCM 加密为 `.sql.gz.enc`，按「系统设置 → 保留策略 → 备份保留天数」清理旧文件；系统设置页也支持「立即备份」并查看最近文件。解密命令见 `docs/deployment.md`，生产建议单独配置 `BACKUP_ENCRYPTION_KEY`。

AI 成本：所有文本/视觉模型调用都经统一闸门检查全局开关、用户授权和每日预算；
token 用量与费用写入 `analyzer_logs`，达到每日预算后自动模式回退规则、显式 LLM 返回预算不足。

旧的 Word 文档、旧 schema 和旧 OpenAPI 已清理；当前契约以 `docs/contracts/` 为准。
