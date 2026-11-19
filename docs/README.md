# OfferDesk 文档索引

> 代码与 `docs/contracts/` 是唯一事实来源；Word 交付物是面向阅读的整理版，接口变更后先导出契约，再重建 Word。

## 当前版本

| 文档 | 当前版本 | 说明 |
| --- | --- | --- |
| 需求文档 | `OfferDesk-需求文档-v0.3.14.docx` | 版本槽位、AI 默认开启 |
| 数据库设计文档 | `OfferDesk-数据库设计文档-v1.12.docx` | `archived_at`、AI 默认开启、导入解析引擎 |
| 用户端接口文档 | `OfferDesk-接口文档-v1.9.7.docx` | 含人工改判、版本覆盖、软性要求降权字段，由 `docs/contracts/openapi-user.json` 生成 |
| 管理端接口契约 | `docs/contracts/openapi-admin.md` | 当前 61 个路径 / 67 个操作，含备份、MFA、AI 开关与密钥配置；旧 v1.10 docx 仅作历史参考 |
| 小程序操作手册 | `OfferDesk-操作手册-v1.19.docx` | 版本切换、AI 使用说明、职业方向与同页选岗、岗位能力库运营、方向转化漏斗、AI 开关与密钥加密 |
| 后台操作手册 | `OfferDesk-后台操作手册-v1.0.docx` | 未受本轮变更影响 |
| 原型操作手册 | `OfferDesk-原型操作手册-v1.0.docx` | 历史原型说明 |
| CI/CD 部署说明 | [`docs/deployment.md`](deployment.md) | GitHub Actions CI/CD、生产 secrets/vars、systemd/Nginx、迁移与回滚 |

> 接口契约以 `docs/contracts/*.json` / `*.md` 为准；docx 是历史导出快照，新增接口（如注销 step-up）以契约文件为准。

## 机器可读契约

- `docs/contracts/openapi-user.json` / `.md`
- `docs/contracts/openapi-admin.json` / `.md`

重新导出：

```powershell
powershell -File docs/tools/export-api-contract.ps1 -BaseUrl http://127.0.0.1:8080
```

重新生成 Word 接口文档：

```powershell
java -jar docs/tools/docx-patcher/target/docx-patcher-1.0.0-shaded.jar `
  new-api-doc docs/contracts/openapi-user.json `
  docs/archive/legacy-docs/OfferDesk-接口文档-v1.9.5.docx `
  docs/OfferDesk-接口文档-v1.9.6.docx `
  $env:TEMP/api-doc.log
```

## 自动化测试

- 后端：`cd backend && mvn test`
- 小程序前端集成：`cd frontend/user-xcx && npm run automation:start && npm run test:integration`
  - 说明与测试数据要求见 `frontend/user-xcx/tests/integration/README.md`
  - 覆盖简历版本切换、快捷删除确认、岗位详情解析来源、AI 使用说明、登录资料回显
- 管理端前端：`cd frontend/admin-web && npm test`
  - 覆盖岗位能力库分页、异步重建任务、设置页权限门禁

## 数据库迁移

以 `docs/migrations/README.md` 为准。当前关键增量：

- `2026-10-28-ai-consent-default-on.sql`：新账号默认开启外部 AI
- `2026-10-28-resume-version-archive.sql`：`resume_versions.archived_at`，最多 3 个可见版本
- `2026-10-28-resume-import-parse-engine.sql`：`resume_imports.parse_engine`，记录导入实际使用 AI 还是规则
- `2026-11-03-career-events.sql`：职业方向漏斗事件；固定保留 180 天
- `2026-11-06-admin-career-tasks.sql`：管理端异步重建任务状态表

## 旧版本

旧的 Word 版本已移动到 `docs/archive/legacy-docs/`，仅用于对照，不要作为当前交付物。`docs/archive/schema/` 中旧 schema 同理。
