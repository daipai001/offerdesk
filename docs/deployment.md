# 部署与 CI / CD

项目提供两种部署方式：

- **Docker Compose**：本地、演示机或单机部署，一键启动 MySQL / Redis / 后端 / 管理端；
- **GitHub Actions + SSH**：生产服务器发布，CI 通过后自动发布。

GitHub Actions 工作流：

- `.github/workflows/ci.yml`：持续集成，只读代码、测试和构建，不部署；
- `.github/workflows/cd.yml`：持续部署，测试通过后打包，通过 SSH 发布到生产服务器。

## 一、Docker 快速启动

适合把整套项目交给别人本地跑起来，或用于一台独立演示机。

### 一键启动

Windows PowerShell：

```powershell
.\deploy\docker-up.ps1
```

如果提示「禁止运行脚本」，先在当前窗口执行 `Set-ExecutionPolicy -Scope Process Bypass`。

Linux / macOS：

```bash
bash deploy/docker-up.sh
```

脚本会：

- 从 `.env.docker.example` 生成 `.env`；
- 随机生成 MySQL 密码、数据库密码、JWT / 管理端 JWT 密钥；
- 执行 `docker compose up -d --build`；
- 启动 MySQL、Redis、后端、管理端。

启动后：

```text
管理端：http://localhost:8081
后端 API：http://localhost:8080
健康检查：http://localhost:8080/api/v1/health
MySQL（仅本机调试）：127.0.0.1:13306
```

端口可在 `.env` 中用 `ADMIN_HOST_PORT` / `BACKEND_HOST_PORT` / `MYSQL_HOST_PORT` 修改；默认把 MySQL 放在 13306，避免和本机已有的 3306 冲突。

头像、简历原文和导出文件默认存在 `offerdesk-data` 卷；要用阿里云 OSS，在 `.env` 设置 `STORAGE_TYPE=oss` 和 `OSS_*`，详见「五、服务器一次性准备」中的文件存储小节。

`db-init` 容器会自动执行基础 schema 和全部增量迁移，并在新库灌入职业方向/能力基线；迁移失败时后端不会启动。

数据库备份由后端每天 03:20 自动执行，文件写入 `offerdesk-data` 卷的 `/data/backups`，默认保留天数取管理端「系统设置 → 保留策略 → 备份保留」。Docker 后端镜像已安装 MySQL 8 客户端，Compose 默认使用 `mysqldump`（不要用 MariaDB 的 `mariadb-dump`：它会把生成列写进 INSERT，MySQL 8 恢复时报 3105）。手动部署可用 `DB_BACKUP_DUMP_COMMAND=/usr/bin/mysqldump` 覆盖。系统设置页支持「立即备份」并查看最近文件。恢复示例：

```bash
# 默认备份是 gzip + AES-GCM 加密：先用镜像内的 BackupCipher 解密，再解压恢复
java -Dloader.main=com.offerdesk.common.security.BackupCipher \
  -cp /app/offerdesk-backend.jar org.springframework.boot.loader.launch.PropertiesLauncher \
  /data/backups/offerdesk-YYYYMMDD-HHMMSS.sql.gz.enc \
  /tmp/offerdesk.sql.gz "$BACKUP_ENCRYPTION_KEY"
gunzip -c /tmp/offerdesk.sql.gz | mysql -uroot -p offerdesk

# 注意：2026-11-27 之前的加密备份是「未压缩 SQL + AES-GCM」，解密后直接导入，不要再 gunzip：
# mysql -uroot -p offerdesk < /tmp/offerdesk.sql
# 可先 `gunzip -t /tmp/offerdesk.sql.gz` 判断；若报 invalid magic，就按未压缩 SQL 处理。

# 若显式设置 DB_BACKUP_ENCRYPTION_ENABLED=false，则生成明文 .sql.gz，可直接：
# gunzip -c /data/backups/offerdesk-YYYYMMDD-HHMMSS.sql.gz | mysql -uroot -p offerdesk
```

备份密钥优先取 `BACKUP_ENCRYPTION_KEY`，未设置时回退到 `ADMIN_JWT_SECRET`；生产建议单独设置，轮换前先确认旧备份仍能解密。生产还应使用专用备份账号（不要 root）并开启 MySQL TLS，账号授权示例见 `docs/sql/create-backup-user.example.sql`；创建后设置 `DB_BACKUP_USER` / `DB_BACKUP_PASSWORD`，TLS 可用时设 `DB_BACKUP_DISABLE_SSL=false`。

### 异地备份（OSS）

默认只保留本地备份。要防范主机/磁盘故障，可在 `.env` 打开异地备份，把每日加密备份同步到阿里云 OSS 的独立前缀（推荐独立私有 bucket，至少保证 `backups/` 前缀不公开）：

```text
BACKUP_OFFSITE_ENABLED=true
BACKUP_OFFSITE_TYPE=oss
BACKUP_OFFSITE_ENDPOINT=https://oss-cn-hangzhou.aliyuncs.com
BACKUP_OFFSITE_BUCKET=your-private-bucket
BACKUP_OFFSITE_PREFIX=backups/
BACKUP_OFFSITE_ACCESS_KEY_ID=...
BACKUP_OFFSITE_ACCESS_KEY_SECRET=...
```

- endpoint / bucket / AK / SK 留空时回退到 `OSS_ENDPOINT` / `OSS_BUCKET` / `OSS_ACCESS_KEY_ID` / `OSS_ACCESS_KEY_SECRET`；已经用 OSS 存文件的部署可只加 `BACKUP_OFFSITE_ENABLED=true`。
- IAM 最小权限：`oss:PutObject`、`oss:GetObject`、`oss:DeleteObject`、`oss:ListObjects`，资源限定到 `acs:oss:*:*:bucket` 与 `acs:oss:*:*:bucket/backups/*`。
- 开启异地备份时必须保持 `DB_BACKUP_ENCRYPTION_ENABLED=true`（否则启动失败）；上传到 OSS 的是已完成 gzip + AES-GCM 加密的 `.sql.gz.enc`。
- 失败行为：本地备份先生成并保留；异地上传失败时 `backupNow` 抛出明确错误（手动备份接口返回失败、定时任务记录错误日志），不会删除本地文件，也不会执行过期清理；OSS 清理失败只记录 warn，不影响备份结果。系统设置页会显示异地备份是否启用。
- OSS 过期清理沿用管理端「备份保留」天数，按对象最后修改时间删除 `backups/offerdesk-*.sql.gz` / `.sql.gz.enc` 的过期对象。

恢复演练建议至少每季度做一次，并优先使用 OSS 上的异地副本：

1. 从 OSS 下载最新一份并核对文件大小：`ossutil cp oss://your-private-bucket/backups/offerdesk-YYYYMMDD-HHMMSS.sql.gz.enc /tmp/`。
2. 按上面的 `BackupCipher` 命令用当前 `BACKUP_ENCRYPTION_KEY`（或回退的 `ADMIN_JWT_SECRET`）解密，并用 `gunzip -t /tmp/offerdesk.sql.gz` 校验压缩包完整。
3. 导入临时恢复库（不要直接覆盖生产库）：
   ```bash
   mysql -uroot -p -e "CREATE DATABASE IF NOT EXISTS offerdesk_restore"
   gunzip -c /tmp/offerdesk.sql.gz | mysql -uroot -p offerdesk_restore
   ```
   再检查 `admin_users`、`users`、`applications` 等关键表行数，并确认可以用备份时的账号登录管理端。
4. 若确实需要恢复生产：先停掉写入流量并额外备份当前库，导入完成后检查 `/api/v1/health/ready` 和管理端登录。

城市、关键词和岗位族 JSON 放在独立目录 `data/dictionaries/`（Docker 挂载到 `/app/dictionaries`），
不要放回源码目录，避免 CD 发布覆盖运营修改。把默认文件从 `backend/src/main/resources/data/`
复制到该目录后即可编辑；应用在 30 秒内自动加载，不需要重建镜像。外部文件损坏会回退到镜像内
classpath 版本。匹配权重、职业权重仍来自环境变量，修改后需要重启 backend。

后端启用 `server.forward-headers-strategy=native`，Nginx 只传真实 `$remote_addr`；不要改回 `$proxy_add_x_forwarded_for`，否则客户端可伪造 `X-Forwarded-For` 绕过登录限流。

`/api/v1/health` 只表示进程存活；负载均衡/发布门禁应使用 `/api/v1/health/ready`，它会检查 MySQL 和 Redis。Swagger/OpenAPI 默认关闭，本地导出契约时设置 `SPRINGDOC_ENABLED=true`；生产不要开启。

### 手动启动

```bash
cp .env.docker.example .env
# 编辑 .env：替换 __MYSQL_ROOT_PASSWORD__、__DB_PASSWORD__、
# __JWT_SECRET__、__ADMIN_JWT_SECRET__，不要保留示例占位符
docker compose up -d --build
```

首次启动后，数据库还没有管理员账号，需要执行一次 bootstrap：

```bash
# 1. 生成 BCrypt 哈希（用 Docker 的 htpasswd，避免额外安装工具）
HASH=$(docker run --rm httpd:2.4-alpine htpasswd -bnBC 10 "" 'YourPassword' \
  | tr -d ':\r\n' | sed 's/^\$2y\$/\$2a\$/')

# 2. 写入管理员和 OPS_ADMIN 角色
#    在 mysql 容器内读取 MYSQL_ROOT_PASSWORD，宿主机不需要再写一遍密码。
docker compose exec -T mysql sh -c 'mysql -uroot -p"$MYSQL_ROOT_PASSWORD" offerdesk' <<SQL
INSERT INTO admin_users (email, password_hash, display_name, status)
VALUES ('ops@example.com', '$HASH', '运营管理员', 'ACTIVE');
INSERT INTO admin_user_roles (admin_id, role_id)
SELECT a.id, r.id FROM admin_users a JOIN admin_roles r ON r.code = 'OPS_ADMIN'
WHERE a.email = 'ops@example.com';
SQL
```

Windows PowerShell 可用 `deploy/docker-up.ps1` 启动后，在 Git Bash 执行上面的命令，或直接把哈希和 SQL 放进 MySQL 客户端执行。

### 常用命令

```bash
docker compose ps
docker compose logs -f backend
docker compose restart backend
docker compose down
docker compose down -v   # 同时删除 MySQL/Redis/文件数据，谨慎
```

`db-init` 是一次性任务；新增迁移后需要重新执行：

```bash
docker compose run --rm db-init
```

Docker Hub 无法访问时，构建会卡在拉取 `mysql` / `maven` / `node` / `nginx` 基础镜像；可以先配置 Docker 镜像加速器，或改用服务器上已缓存的镜像。

## 二、CI 做什么

每次 push / pull request（以及手动触发）运行：

1. **Backend tests**
   - JDK 21
   - `mvn -B test`
   - 打包 jar 并上传 `backend-jar` artifact
2. **Admin build**
   - Node 20
   - `npm ci`
   - `npm audit --omit=dev`（生产依赖审计）
   - `npm test`
   - `npm run build`
   - 上传 `admin-dist` artifact
3. **Database init smoke**
   - 用 MySQL 8.4 service 执行 `deploy/init-db.sh`
   - 断言表数量、88 个能力、259 个别名
4. **Docker image build**
   - 构建后端与管理端镜像，防止 Dockerfile 漂移
5. **Mini program syntax**
   - 对所有小程序 `.js` 执行 `node --check`
6. **Real mini program regression**
   - 配置 `XCX_REGRESSION_ENABLED=true` 与自托管 Windows runner 后执行 18 项真实集成测试

CI 不接触生产环境，也不读取部署密钥。

## 三、CD 做什么

`cd.yml` 由以下事件触发：

- push 到 `main`
- push `v*` tag
- 手动 `workflow_dispatch`

流程（当前生产使用 Docker Compose）：

```text
build job
  ├─ 后端 mvn package（包含测试）
  ├─ 管理端 npm ci / audit / test / build
  └─ 打包源码 release：git archive 生成 offerdesk-src.tar.gz + remote-deploy-docker.sh
        ↓
deploy job（environment: production）
  ├─ 校验部署 secrets
  ├─ 上传 release 到服务器 /tmp/offerdesk-release-<sha>
  ├─ remote-deploy-docker.sh
  │    ├─ 备份现有 .env 和 docker-compose.yml
  │    ├─ 解包源码到 APP_DIR（默认 /opt/offerdesk-src）
  │    ├─ docker compose config 校验
  │    ├─ docker compose up -d --build（db-init 自动执行未应用迁移）
  │    └─ 轮询 /api/v1/health/ready
  └─ 可选健康检查 DEPLOY_HEALTH_URL
```

> CD 只覆盖源码，不会覆盖服务器的 `.env`。数据库密码、JWT、AI/微信/OSS 密钥仍由服务器上的 `/opt/offerdesk-src/.env` 管理。

为了首次接入不出现“每次 push 都失败”，deploy job 默认要求仓库变量：

```text
DEPLOY_ENABLED=true
```

配置好 secrets / vars 后再打开它。手动 `workflow_dispatch` 不受该变量限制。

## 四、GitHub 配置

在 GitHub 仓库的 **Settings → Environments** 创建 `production` 环境，然后配置：

### Secrets

| 名称 | 必填 | 说明 |
| --- | --- | --- |
| `DEPLOY_HOST` | 是 | 生产服务器域名或 IP |
| `DEPLOY_USER` | 是 | SSH 用户；需要执行部署脚本的 sudo 权限 |
| `DEPLOY_SSH_KEY` | 是 | SSH 私钥（建议使用 ed25519，只给部署用户） |
| `DEPLOY_PORT` | 否 | SSH 端口，默认 22 |

### Repository variables

| 名称 | 必填 | 示例 | 说明 |
| --- | --- | --- | --- |
| `DEPLOY_ENABLED` | 是 | `true` | 打开后 push main 才会自动部署 |
| `DEPLOY_APP_DIR` | 否 | `/opt/offerdesk-src` | Docker Compose 源码目录；默认 `/opt/offerdesk-src` |
| `DEPLOY_HEALTH_URL` | 否 | `https://myhyw.asia/api/v1/health/ready` | 部署后健康检查地址；默认生产域名 |
| `VITE_API_BASE_URL` | 否 | 留空 | 管理端 API 地址；同域部署留空，生产走相对地址 |

`DEPLOY_SSH_KEY` 只放 Secrets，不要写进仓库。

## 五、服务器一次性准备

> 以下是旧版原生 systemd 部署说明，仅保留兼容。当前生产使用 Docker Compose，
> 服务器准备见「一、Docker 快速启动」；CD 通过 `remote-deploy-docker.sh` 覆盖
> `/opt/offerdesk-src` 源码并执行 `docker compose up -d --build`，不会覆盖 `.env`。

以下示例假定：

```text
应用用户：offerdesk
后端目录：/opt/offerdesk
管理端目录：/var/www/offerdesk-admin
环境文件：/etc/offerdesk/backend.env
systemd 服务：offerdesk-backend
Nginx 服务：nginx
```

### 1. 用户和目录

```bash
sudo useradd --system --create-home --shell /usr/sbin/nologin offerdesk
sudo mkdir -p /opt/offerdesk/releases
sudo mkdir -p /var/www/offerdesk-admin/releases
sudo mkdir -p /etc/offerdesk
sudo chown -R offerdesk:offerdesk /opt/offerdesk /var/www/offerdesk-admin
```

### 2. 后端环境变量

把 `.env.example` 复制到 `/etc/offerdesk/backend.env`，填入真实数据库、Redis、JWT、微信和 AI 配置：

```bash
sudo install -m 600 -o root -g root .env.example /etc/offerdesk/backend.env
sudo editor /etc/offerdesk/backend.env
```

`DB_URL` 必须是 MySQL JDBC URL，CD 的迁移脚本会从它解析 host / port / database：

```text
jdbc:mysql://127.0.0.1:3306/offerdesk?useUnicode=true&characterEncoding=utf8&serverTimezone=UTC
```

持久化文件必须放在 release 目录之外，否则切换版本后新 release 会看不到旧数据：

```bash
sudo mkdir -p /var/lib/offerdesk/avatars /var/lib/offerdesk/exports /var/lib/offerdesk/resumes
sudo chown -R offerdesk:offerdesk /var/lib/offerdesk
```

在 `backend.env` 中设置绝对路径：

```text
AVATAR_DIR=/var/lib/offerdesk/avatars
EXPORT_DIR=/var/lib/offerdesk/exports
RESUME_DIR=/var/lib/offerdesk/resumes
```

systemd 模板已经配置 `StateDirectory=offerdesk`，会自动创建 `/var/lib/offerdesk` 并归属应用用户；上面的子目录再手动创建一次。

服务器需要安装 `mysql` 客户端（仅用于迁移），并保证部署用户可执行 `sudo` 读取该文件和执行部署脚本。

### 3. systemd

```bash
sudo cp deploy/offerdesk-backend.service /etc/systemd/system/offerdesk-backend.service
sudo systemctl daemon-reload
sudo systemctl enable offerdesk-backend
```

模板里的 `ExecStart` 使用：

```text
/opt/offerdesk/current/offerdesk-backend.jar
```

因此 CD 只需要切换 `current` 软链再 restart，不需要改 service 文件。

### 4. Nginx

```bash
sudo cp deploy/nginx-admin.conf /etc/nginx/conf.d/offerdesk-admin.conf
# 修改 server_name、证书路径、域名
sudo nginx -t
sudo systemctl reload nginx
```

Nginx 的 `root` 指向：

```text
/var/www/offerdesk-admin/current
```

CD 每次发布创建新 release 目录并切换软链，Nginx reload 后生效。

管理端与 `/admin/**`、`/api/v1/health` 同域，避免额外 CORS 配置；如果前后端分域，设置 `VITE_API_BASE_URL` 并在后端配置 `CORS_ALLOWED_ORIGINS`。

### 5. 文件存储（本地 / OSS）

默认 `STORAGE_TYPE=local`，使用 `AVATAR_DIR` / `RESUME_DIR` / `EXPORT_DIR` 三个本地目录：

```text
AVATAR_DIR=/var/lib/offerdesk/avatars
EXPORT_DIR=/var/lib/offerdesk/exports
RESUME_DIR=/var/lib/offerdesk/resumes
```

存储内容：

- 头像：`avatars/`，公共读，前端直接用 URL 展示；
- 简历原文：`resumes/`，私有，保留 7 天后清理；
- 导出文件：`exports/`，私有，保留 24 小时后清理；
- 岗位截图：只送视觉模型 OCR，不落盘。

这些目录不在 release 目录里，切换版本不会丢；需要随 MySQL 一起备份。多实例部署时不能各用各的本地目录，必须换成 OSS 或共享文件系统。

使用阿里云 OSS 时，在 `backend.env` / `.env` 中设置：

```text
STORAGE_TYPE=oss
OSS_ENDPOINT=https://oss-cn-hangzhou.aliyuncs.com
OSS_BUCKET=your-bucket
OSS_ACCESS_KEY_ID=...
OSS_ACCESS_KEY_SECRET=...
# 可选：头像 CDN/自定义域名
OSS_PUBLIC_BASE_URL=https://cdn.example.com
```

对象前缀默认是 `avatars/`、`resumes/`、`exports/`，可通过 `OSS_AVATAR_PREFIX` / `OSS_RESUME_PREFIX` / `OSS_EXPORT_PREFIX` 覆盖。

权限要求：

- `avatars/` 需要公共读；后端上传头像时会给对象设置 `public-read`，Bucket 不能开启「阻止公共访问」。
- `resumes/`、`exports/` 保持私有，只由后端鉴权后流式读取，不直接暴露对象 URL。
- 给后端使用独立 RAM 账号，只授予目标 Bucket 的最小权限：

```json
{
  "Version": "1",
  "Statement": [
    {
      "Effect": "Allow",
      "Action": [
        "oss:PutObject",
        "oss:GetObject",
        "oss:DeleteObject",
        "oss:ListObjects"
      ],
      "Resource": [
        "acs:oss:*:*:your-bucket",
        "acs:oss:*:*:your-bucket/avatars/*",
        "acs:oss:*:*:your-bucket/resumes/*",
        "acs:oss:*:*:your-bucket/exports/*"
      ]
    }
  ]
}
```

已有本地文件不会自动搬移。头像旧地址 `/media/avatars/**` 仍会从本地目录提供；简历原文 7 天、导出文件 24 小时后自然过期。需要保留历史文件时，先迁移到 OSS 再切换 `STORAGE_TYPE`。

### 6. 部署用户 sudo

当前 workflow 通过 SSH 执行：

```text
sudo env ... bash /tmp/offerdesk-release-<sha>/remote-deploy-backend.sh
sudo env ... bash /tmp/offerdesk-release-<sha>/remote-deploy-admin.sh
```

因此部署用户需要有 sudo 权限。生产建议：

- 使用专用部署用户，不要复用个人账号；
- SSH key 限制来源 IP；
- 用 `/etc/sudoers.d/offerdesk-deploy` 只放开部署所需的 systemctl / nginx / 脚本执行权限；
- 不要把 sudo 权限开放给整个用户组。

如果不想给部署用户 sudo，可以把两个远程脚本预先安装到服务器，改成由 root 或受控的部署代理执行；workflow 里只调用固定入口。

## 六、发布与回滚

### 正常发布

```text
push main / tag / 手动 workflow_dispatch
→ build 跑测试
→ deploy 校验 secrets/vars
→ 上传 release
→ 执行迁移
→ 切换软链
→ restart / reload
→ 健康检查
```

### 回滚

后端脚本在切换前记录上一个 `current` 指向；新服务启动失败会自动切回。手动回滚：

```bash
sudo ln -sfn /opt/offerdesk/releases/<上一个 sha> /opt/offerdesk/current
sudo systemctl restart offerdesk-backend
```

管理端：

```bash
sudo ln -sfn /var/www/offerdesk-admin/releases/<上一个 sha> /var/www/offerdesk-admin/current
sudo systemctl reload nginx
```

默认保留最近 5 个 release（`KEEP_RELEASES` 可覆盖）。

### 迁移注意

- 迁移在切换软链前执行；失败则不会发布新版本。
- 已执行的迁移记录在 `schema_migrations`，不会重复执行。
- 生产首次部署前请先备份数据库。
- 迁移脚本需要 `mysql` 客户端；如果服务器没有，设置 `DEPLOY_RUN_MIGRATIONS=false`，由 DBA 单独执行迁移。
- CD 的 `remote-deploy-backend.sh` 只负责已有库升级：空库会明确报错，必须先执行 `deploy/init-db.sh` 建基础 schema；迁移顺序已固定多简历三件套并剥离历史 `USE offerdesk;`。
- 已有库升级到能力字典版本时，`docs/migrations/manual/seed-match-aliases.sql` 不会自动执行；需手动执行一次并确认 `capability_aliases` 至少 259 行，否则匹配别名会缺失。
- `2026-11-10-drop-physical-foreign-keys.sql` 会删除所有物理外键，保留字段和索引；发布后执行 `docs/sql/check-orphans.sql`，所有查询应返回 0 行。新库通过 `init-db.sh` / `init-db.ps1` 创建后也会自动校验外键数量必须为 0。
- `2026-11-19-purge-user-missing-tables.sql` 重建 `purge_user`，补齐物理外键删除后遗漏的画像、AI 分析、职业事件、能力证据、岗位能力抽取等表；已有库升级时必须执行，否则注销后这些表会留下孤儿数据。
- `2026-11-19-file-cleanup-tasks.sql` 新增注销文件清理 outbox；已有库升级时也必须执行，否则注销会在文件删除失败时留下无法追踪的简历/导出/头像。
- `2026-11-21-match-report-version.sql` 给匹配报告增加 `version` 乐观锁；已有库升级时必须执行，否则人工改判接口会因缺少列失败。
- `2026-11-21-performance-indexes.sql` 补高频查询索引；迁移会按索引名判断，重复执行不会报错，但大表首次加索引仍建议在低峰期执行。

## 七、本地验证

```bash
# 后端
cd backend
mvn -B test
mvn -B -DskipTests package

# 管理端
cd frontend/admin-web
npm ci
npm audit --omit=dev
npm test
npm run build
```

CI/CD 文件修改后，建议先在 fork 或测试环境跑一次 `workflow_dispatch`，确认 secrets、sudo、systemd、Nginx 路径都正确。
