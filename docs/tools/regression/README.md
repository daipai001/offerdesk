# 管理端回归脚本

两套脚本，用来在改动后快速确认后台没有回归：

| 脚本 | 覆盖 |
| --- | --- |
| `admin-api-e2e.ps1` | 认证、验证码单次有效、refresh 轮换、MFA、权限 403、总览、用户、导出/删除工单（含撤销）、解析、匹配复核、规则发布回滚、审计、设置、管理员护栏 |
| `admin-ui-walk.js` | 无头 Chrome 实际点一遍：登录页、总览、用户搜索/详情、设置保存回填、工单页「撤销申请」、解析/审计/匹配/规则页、只读角色的按钮禁用 |

## 前置条件

1. 后端已启动（默认 `http://127.0.0.1:8080`），且 `offerdesk.admin.captcha.debug-code=true`。
   两个脚本都用接口返回的 `debug_code` 自动过图形验证码，关掉这个开关脚本会直接报错退出。
2. UI 走查还需要 `frontend/admin-web` 的 Vite dev server（默认 `http://localhost:5173`）和本机 Chrome。
3. 接口脚本里匹配、规则、数据清理相关用例需要 MySQL 访问权限；不配置则自动跳过这些用例。

## 接口回归

```powershell
# 方式一：命令行参数
powershell -File docs/tools/regression/admin-api-e2e.ps1 `
  -AdminPassword <管理员口令> `
  -MfaSecret <管理员TOTP密钥，已绑定MFA时必填> `
  -Mysql "D:\software\MySQL\mysql-8.4.7-winx64\bin\mysql.exe" `
  -DbPassword <数据库口令>

# 方式二：环境变量
$env:OFFERDESK_ADMIN_PASSWORD = '<口令>'
$env:OFFERDESK_MFA_SECRET = '<管理员TOTP密钥，已绑定MFA时必填>'
$env:OFFERDESK_MYSQL = 'D:\software\MySQL\mysql-8.4.7-winx64\bin\mysql.exe'
$env:OFFERDESK_DB_PASSWORD = '<数据库口令>'
powershell -File docs/tools/regression/admin-api-e2e.ps1
```

常用参数：

| 参数 | 默认 | 说明 |
| --- | --- | --- |
| `-BaseUrl` | `http://127.0.0.1:8080` | 后端地址 |
| `-AdminEmail` / `-AdminPassword` | `offerdesk` / 环境变量 | 管理员账号 |
| `-MfaSecret` / `OFFERDESK_MFA_SECRET` | 无 | 管理员已绑定 MFA 时填写 TOTP 密钥；脚本会生成动态码完成第二步登录 |
| `-Mysql` / `-DbName` / `-DbUser` / `-DbPassword` | 环境变量 / `offerdesk` / `root` / 环境变量 | 数据库连接（可选） |
| `-UserId` | `1` | 用户/工单用例使用的演示用户（会临时禁用再恢复，务必用闲置账号） |
| `-JobId` / `-JobOwnerId` | `3` / 自动查库 | 匹配用例使用的岗位及其归属用户 |
| `-ExportDir` | `<仓库>/backend/data/exports` | 导出文件目录，清理测试导出时连文件一起删 |
| `-AllowParseRewrite` | 关闭 | 打开后会真跑一次「规则模式重解析 / 失败重试」，会改写该岗位的解析结果 |

退出码：`0` 全过，`2` 有失败项。输出末尾会打印 `PASS/FAIL/TOTAL` 和失败清单。

## UI 走查

```powershell
cd docs/tools/regression
npm install
$env:OFFERDESK_ADMIN_PASSWORD = '<口令>'
npm run walk
```

可选环境变量：

| 变量 | 默认 | 说明 |
| --- | --- | --- |
| `OFFERDESK_API_BASE` | `http://127.0.0.1:8080` | 后端地址 |
| `OFFERDESK_APP_BASE` | `http://localhost:5173` | 管理端 dev server |
| `OFFERDESK_ADMIN_EMAIL` | `offerdesk` | 管理员账号 |
| `OFFERDESK_ADMIN_PASSWORD` | 无（必填） | 管理员口令 |
| `OFFERDESK_MFA_SECRET` | 无 | 管理员已绑定 MFA 时填写 TOTP 密钥 |
| `OFFERDESK_CHROME` | `C:\Program Files\Google\Chrome\Application\chrome.exe` | Chrome 路径 |
| `OFFERDESK_TEST_USER_ID` | `1` | 工单用例使用的演示用户（会临时禁用再恢复，务必用闲置账号） |
| `OFFERDESK_SHOTS_DIR` | `./screenshots` | 截图输出目录（已 gitignore） |

截图按 `01-login` … `14-viewer-request-detail` 编号输出，方便对照。

## 数据与清理

- 会新建并撤销一张删除工单、新建并交付一张导出工单、临时改一次 `timeout_seconds` 再改回、
  创建/删除一个只读管理员；配置了数据库时还会造一条匹配报告和若干规则版本。
- 脚本的 `finally` 会按 id 精确删除这些测试数据，并把用户状态恢复为 `ACTIVE`；
  规则版本按「本次新产生的自增 id」删除，不会动仓库里已有的版本；导出工单的文件也会一并删除，
  避免在 `backend/data/exports` 下留下孤儿文件。
- 审计日志按只追加设计保留，不做清理。
