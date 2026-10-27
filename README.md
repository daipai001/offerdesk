# OfferDesk

OfferDesk 求职投递作战台：Spring Boot 3 + MySQL 8 + Redis 后端，微信小程序前端。

## 目录

- `backend/`：Java 21 / Spring Boot 后端
- `frontend/`：原生微信小程序
- `docs/`：产品、接口、数据库与原型资料
- `docs/migrations/`：可增量执行的数据库迁移
- `docs/planned/`：尚未实现的规划项（当前包含管理端契约）

## 环境要求

- JDK 21
- Maven 3.9+
- MySQL 8.0.16+
- Redis 6+
- 微信开发者工具（前端）

## 本地启动

### 1. 数据库

新数据库依次执行：

```powershell
# 如果 mysql 不在 PATH，先指定完整路径
$mysql = 'C:\Program Files\MySQL\MySQL Server 8.4\bin\mysql.exe'

& $mysql -uroot -p -e "CREATE DATABASE IF NOT EXISTS offerdesk CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci"
Get-Content -Raw 'docs/schema-v1.8(1).sql' | & $mysql -uroot -p --default-character-set=utf8mb4 offerdesk
Get-Content -Raw 'docs/schema-v1.9-admin.sql' | & $mysql -uroot -p --default-character-set=utf8mb4 offerdesk
cd backend
./scripts/migrate.ps1 -Mysql $mysql
```

已有数据库先备份，然后只登记现有迁移：

```powershell
cd backend
./scripts/migrate.ps1 -Baseline
# 如果 mysql 不在 PATH：
# ./scripts/migrate.ps1 -Mysql 'C:\Program Files\MySQL\MySQL Server 8.4\bin\mysql.exe' -Baseline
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
接口文档：`http://127.0.0.1:8080/swagger-ui.html`

### 3. 前端

用微信开发者工具打开 `frontend/` 目录，修改 `frontend/config/index.js` 中的地址：

- 开发环境默认使用局域网地址，也可以通过本地缓存覆盖：
  `wx.setStorageSync('offerdesk.apiBaseUrl', 'http://192.168.x.x:8080/api/v1')`
- 体验版/正式版必须替换成已配置的 HTTPS 合法域名。
- 共享的 `project.config.json` 已开启域名校验；本地 HTTP 联调可在被忽略的 `project.private.config.json` 中临时关闭 `urlCheck`，发布前请按微信要求配置 request/upload/download 合法域名。

## 生产配置

不要把生产密钥写进仓库。使用环境变量（参考根目录 `.env.example`），至少设置：

- `JWT_SECRET`（每个环境不同，至少 32 字节）
- `DB_URL`、`DB_USERNAME`、`DB_PASSWORD`
- `REDIS_HOST`、`REDIS_PORT`、`REDIS_PASSWORD`
- `WECHAT_APP_ID`、`WECHAT_APP_SECRET`
- `WECHAT_MOCK_LOGIN=false`
- `AI_API_KEY`、`AI_VISION_API_KEY`（按需）

注意：

- `application-local.yml` 是本地文件，不要提交；如果密钥曾经出现在共享目录或构建产物中，请立即轮换。
- `mvn package` 已排除 `application-local.yml`，不要把旧 `target` 目录直接分发。
- 生产必须使用 HTTPS，并在微信后台配置合法域名。

### 密钥轮换

- **JWT**：修改 `offerdesk.jwt.secret`（或 `JWT_SECRET`）为新的随机值并重启；旧 token 会立即失效，用户需要重新登录。
- **DeepSeek / OpenCode / 其他模型**：在对应平台控制台创建新 key、删除旧 key，然后更新 `AI_API_KEY` / `AI_VISION_API_KEY` 或本地配置。
- **微信 AppSecret**：在小程序后台「开发管理 → 开发设置」重置 AppSecret，更新 `WECHAT_APP_SECRET` 后重启后端。
- **数据库密码**：修改数据库账号密码后同步更新 `DB_PASSWORD`；不要继续使用 root 账号运行生产服务。

第三方平台的密钥只能在对应平台后台重置，本仓库代码无法代替你完成这一步。

## 测试

```powershell
cd backend
mvn test
```

当前测试覆盖游标编解码、脱敏、JWT 轮换、限流、岗位族映射和异步导出任务。新增业务逻辑时请补充对应测试。

## 数据导出

导出改为异步任务：

1. `POST /api/v1/exports` 立即返回 `RUNNING` 任务；
2. 前端轮询 `GET /api/v1/exports/{id}`；
3. 状态变为 `DONE` 后 `download_url` 才可用。

导出使用独立线程池，避免占用 Web 请求线程；超过 2 小时仍停留在 `RUNNING` 的任务会被定时清理为 `FAILED`。

## 当前范围

本仓库已实现用户端后端与小程序。`docs/planned/openapi-admin-v1.9.yaml` 是管理端规划契约，管理端 API/页面尚未实现；`docs/archive/` 中的旧 OpenAPI 仅用于历史对照，当前契约以 `/v3/api-docs` 为准。
