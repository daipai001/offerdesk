# 数据库迁移

## 规则

- 物理外键：`2026-11-10-drop-physical-foreign-keys.sql` 会统一删除全部 FOREIGN KEY；后续新增表不要再写物理外键，归属关系由应用层校验，并定期执行 `docs/sql/check-orphans.sql`。
- 注销清理：`2026-11-19-purge-user-missing-tables.sql` 重建 `purge_user`，补齐画像、AI 分析、职业事件、能力证据、岗位能力抽取等表。新增带 `user_id` 的表时必须同步更新该存储过程和巡检 SQL。
- 文件清理：`2026-11-19-file-cleanup-tasks.sql` 新增 `file_cleanup_tasks` outbox，注销时登记导出/简历/头像清理目标，失败由定时任务按指数退避重试。
- 匹配并发：`2026-11-21-match-report-version.sql` 给 `match_reports` 增加 `version` 乐观锁，人工改判并发时返回 409 而不是互相覆盖。
- 性能索引：`2026-11-21-performance-indexes.sql` 为管理端用户列表、职业事件、岗位选择、投递提醒、导出和后台任务补索引；迁移内部按索引名判断，可重复执行。

- 迁移文件默认按文件名排序执行，只能追加，不要修改已经执行过的文件。
- 新环境推荐直接用一键脚本，它会建库、执行基础 schema、补跑全部增量迁移，并在新库灌入职业方向/能力基线：
  - Windows：`deploy/init-db.ps1`（`-SkipCareerSeed` 可跳过基线）
  - Linux / macOS：`deploy/init-db.sh`（`SEED_CAREER=false` 可跳过基线）
  - Docker：`docker compose` 的 `db-init` 服务
  脚本固定了多简历三件套的执行顺序，并会剥离历史迁移里的 `USE offerdesk;`，支持自定义库名。
- 手工执行时顺序为：
  1. `docs/schema-v1.8(1).sql`
  2. `docs/schema-v1.9-admin.sql`
  3. `backend/scripts/migrate.ps1`
- 基础 schema 冻结在 v1.8 口径（例如 `jobs.decision` 默认值仍是 `UNDECIDED`、没有 `resumes` 表），由本目录的增量改正到当前结构，不要直接改基础文件。
- 已有数据库第一次接入迁移脚本时，先备份，再执行：
  `backend/scripts/migrate.ps1 -Baseline`
  该命令只登记现有迁移，不重复执行 SQL。
- 备份文件已移到 `docs/backups/`，不会被迁移脚本执行。
- 历史增量 `schema-v1.10` ~ `schema-v1.15` 已归档到 `docs/archive/schema/`，仅用于对照，不要重复执行。
- 多简历相关增量按顺序执行：
  1. `2026-10-27-multi-resume.sql`：新增 `resumes`，能力条目和版本挂到 `resume_id`
  2. `2026-10-27-multi-resume-purge.sql`：注销清理补充 `resumes`
  3. `2026-10-27-multi-resume-import-target.sql`：`resume_imports` 记录上传时的目标简历
- 外部 AI 授权增量：
  - `2026-10-27-ai-consent.sql`：`users.ai_consent` 初始默认 0，未授权时只走本地规则
  - `2026-10-28-ai-consent-default-on.sql`：新账号默认开启外部 AI（默认 1）；登录页隐私说明同步告知，可在「我的 → 数据与隐私」关闭
- 简历版本槽位增量：
  - `2026-10-28-resume-version-archive.sql`：`resume_versions` 增加 `archived_at`，支持每份简历最多 3 个可见版本、旧版本归档保留历史报告
- 解析来源增量：
  - `2026-10-28-resume-import-parse-engine.sql`：`resume_imports` 增加 `parse_engine`，前端显示本次导入使用「外部 AI / 本地规则」
- 任务建议话术增量：
  - `2026-11-02-task-suggested-message.sql`：`follow_up_tasks` 增加 `suggested_message`，任务完成时保存当时看到的建议话术，便于完成后回看
- 解析自动重试增量：
  - `2026-10-28-jobs-parse-retry-index.sql`：`jobs` 增加 `(parse_status, updated_at)` 索引，供失败岗位自动重试调度扫描
- 保留策略清理增量：
  - `2026-10-28-retention-indexes.sql`：`audit_logs` 与 `analyzer_logs` 增加 `created_at` 索引，供按天清理过期日志
- 职业方向基础字典：
  - `2026-11-03-career-direction-foundation.sql`：方向、能力、能力别名、方向-能力基线表
  - `docs/migrations/manual/seed-career-baseline.sql`：9 个细分方向、60 个能力、140 个别名、94 条方向基线，手动维护
  - `docs/migrations/manual/seed-career-families.sql`：9 个跨行业职业大类、22 个跨行业能力、60 个别名、50 条大类基线；解决只有技术方向的问题
  - `docs/migrations/manual/seed-career-expanded-directions.sql`：新增 12 个通用方向 + 47 条方向基线，覆盖市场、销售、人力、法务行政、采购、质量制造、教学、医疗、金融分析、风控、设计、其他
  - 当前规模：30 个方向（9 个大类 + 21 个细分/通用方向）、88 个能力、259 个别名、191 条基线
  - `docs/migrations/manual/seed-career-alias-fixes.sql`：人工核对后补充的岗位能力别名（竞品调研、看板、活动执行、薪酬绩效、预算管理等）
  - `docs/migrations/manual/seed-match-aliases.sql`：匹配引擎补充 Go、机器学习、AI 工具、学习能力、自驱力、责任心，以及“前后端开发、AI编程助手、至少一门语言”等别名；新库由 `init-db` 自动执行，已有库需手动执行一次
- 公共岗位能力库：
  - `2026-11-03-career-market-corpus.sql`：`job_title_clusters`、`job_market_samples`、`job_market_sample_capabilities`、`job_cluster_capabilities`，以及 `career.read` / `career.manage` 权限
  - 公共表只保存去标识化样本（标题、公司、城市、薪资、方向、归一化能力），不保存 `user_id`、岗位 ID 或原始 JD
- 职业方向反馈：
  - `2026-11-04-career-feedback.sql`：`career_direction_feedback`，按用户 + 方向唯一，保存感兴趣/不感兴趣/已投递；只进入私人数据，不进入公共能力库
- 用户能力证据：
  - `2026-11-04-career-capability-evidence.sql`：`user_capability_snapshots`、`user_capability_evidence`、`user_capability_overrides`
  - 只有简历条目指纹变化时才重算能力证据；用户确认/排除优先于自动抽取结果
- 岗位能力抽取：
  - `2026-11-04-job-capability-extractions.sql`：`job_capability_extractions`，保存用户岗位要求项归一后的能力、权重、置信度和要求项关联
  - 私人数据，带 `user_id` / `job_id`；与公共 `job_market_sample_capabilities` 分离，注销时随用户数据删除
- 职业方向漏斗：
  - `2026-11-03-career-events.sql`：`career_events`，记录方向页打开、选岗、报告、优化、投递和反馈事件；只用于后台聚合，不进入公共能力库；固定保留 180 天
- 管理端异步任务：
  - `2026-11-06-admin-career-tasks.sql`：`admin_career_tasks`，持久化公共岗位库重建、能力抽取重算的状态、进度和结果
- 匹配引擎升级：
  - `2026-11-09-match-engine-version.sql`：`match_reports.engine_version` 扩到 32，容纳 `match-capability-v2`
  - `docs/migrations/manual/seed-match-aliases.sql`：补充匹配用能力/别名；已有库请手动执行一次
- 管理端 AI 助手：
  - `2026-12-01-admin-assistant.sql`：新增 `assistant.use` 权限，授予 `OPS_ADMIN` / `OPS_VIEWER`；该权限不要求 MFA，底层解析/匹配/总览仍分别校验 `parse.read` / `match.read` / `user.read`
- 管理端删除工单状态：
  - `2026-12-01-admin-deletion-previous-status.sql`：`deletion_requests.previous_user_status`，撤销时恢复注销前的 `ACTIVE` / `DISABLED`，避免误激活已禁用账号
- 不要把包含 `DROP TABLE` 的 mysqldump 文件放进本目录。

## 示例

```powershell
# 查看将执行哪些迁移
backend/scripts/migrate.ps1 -DryRun

# 已有数据库登记基线
backend/scripts/migrate.ps1 -Baseline

# 执行未应用的迁移
backend/scripts/migrate.ps1
```

如果 `mysql` 不在 PATH，用 `-Mysql` 指定完整路径：

```powershell
backend/scripts/migrate.ps1 -Mysql 'C:\Program Files\MySQL\MySQL Server 8.4\bin\mysql.exe' -Baseline
```

脚本使用 `schema_migrations` 表记录执行历史。生产环境建议由 CI/CD 在发布前执行，并保留数据库备份。

## 演示数据（手动，不参与自动迁移）

`docs/migrations/manual/seed-demo-data.sql` 用于本地演示库：

- 给测试账号补求职画像（默认 user 58，目标城市广州）；
- 补一版已发布的岗位族规则和技能别名规则；
- 只补缺失数据，不覆盖已有画像，可重复执行。

PowerShell 直接用管道会按控制台编码转换中文，导致规则关键词变成 `??`。请用 `cmd` 重定向执行：

```powershell
$mysql = 'C:\Program Files\MySQL\MySQL Server 8.4\bin\mysql.exe'
cmd /c "`"$mysql`" --user=root --password=<密码> --database=offerdesk --default-character-set=utf8mb4 < `"docs/migrations/manual/seed-demo-data.sql`""
```

岗位、匹配报告、投递、面试、任务和导出等演示活动数据用：

```powershell
node docs/tools/seed-demo-activity.js
```
