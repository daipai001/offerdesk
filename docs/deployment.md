# CI / CD

项目使用 GitHub Actions：

- `.github/workflows/ci.yml`：持续集成，只读代码、测试和构建，不部署；
- `.github/workflows/cd.yml`：持续部署，测试通过后打包，通过 SSH 发布到生产服务器。

## 一、CI 做什么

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
3. **Mini program syntax**
   - 对所有小程序 `.js` 执行 `node --check`

CI 不接触生产环境，也不读取部署密钥。

## 二、CD 做什么

`cd.yml` 由以下事件触发：

- push 到 `main`
- push `v*` tag
- 手动 `workflow_dispatch`

流程：

```text
build job
  ├─ 后端 mvn package（包含测试）
  ├─ 管理端 npm ci / audit / test / build
  └─ 打包 release：jar、admin-dist.tar.gz、migrations.tar.gz、远程部署脚本
        ↓
deploy job（environment: production）
  ├─ 校验部署 secrets / vars
  ├─ 上传 release 到服务器 /tmp/offerdesk-release-<sha>
  ├─ remote-deploy-backend.sh
  │    ├─ 解包到 /opt/offerdesk/releases/<sha>
  │    ├─ 执行未应用的 docs/migrations/*.sql
  │    ├─ 切换 /opt/offerdesk/current 软链
  │    └─ systemctl restart；失败自动切回上一个 release
  ├─ remote-deploy-admin.sh
  │    ├─ 解包到 /var/www/offerdesk-admin/releases/<sha>
  │    ├─ 切换 current 软链
  │    └─ nginx -t + reload
  └─ 可选健康检查 DEPLOY_HEALTH_URL
```

为了首次接入不出现“每次 push 都失败”，deploy job 默认要求仓库变量：

```text
DEPLOY_ENABLED=true
```

配置好 secrets / vars 后再打开它。手动 `workflow_dispatch` 不受该变量限制。

## 三、GitHub 配置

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
| `DEPLOY_APP_DIR` | 是 | `/opt/offerdesk` | 后端 release 根目录 |
| `DEPLOY_ADMIN_DIR` | 是 | `/var/www/offerdesk-admin` | 管理端静态文件根目录 |
| `DEPLOY_SERVICE_NAME` | 否 | `offerdesk-backend` | systemd 服务名 |
| `DEPLOY_ENV_FILE` | 否 | `/etc/offerdesk/backend.env` | 后端环境变量文件，迁移脚本从这里读 DB 配置 |
| `DEPLOY_RUN_MIGRATIONS` | 否 | `true` | 是否在发布时自动执行迁移；`false` 可跳过 |
| `DEPLOY_NGINX_SERVICE` | 否 | `nginx` | reload 的 Nginx 服务名 |
| `DEPLOY_HEALTH_URL` | 否 | `https://admin.example.com/api/v1/health` | 部署后健康检查地址 |
| `VITE_API_BASE_URL` | 否 | `https://admin.example.com` | 管理端 API 地址；同域部署可留空，生产会走相对地址 |

`DEPLOY_SSH_KEY` 只放 Secrets，不要写进仓库。

## 四、服务器一次性准备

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

### 5. 部署用户 sudo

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

## 五、发布与回滚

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

## 六、本地验证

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
