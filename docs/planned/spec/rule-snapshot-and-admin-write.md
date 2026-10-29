# 设计稿：规则快照正式结构 & 管理员账号写接口规则

- 日期：2026-10-28
- 状态：已实施（C1 规则物化、C2 管理员写接口、C3 契约更新均已完成）
- 关联：[schema-v1.9-admin.sql](file:///d:/项目/offerdesk/docs/schema-v1.9-admin.sql)、[openapi-admin-v1.9.yaml](file:///d:/项目/offerdesk/docs/planned/openapi-admin-v1.9.yaml)

---

## A. 规则快照正式结构（schema v2）

### A1 信封与类型

```json
{
  "schema_version": 2,
  "rules": [ /* 见下，每条为对象 */ ]
}
```

- `schema_version` 缺省按 2 处理；值不是 2 → 400。
- `rules` 允许 0..2000 条；0 条合法，但**发布 0 条会清空该类型当前生效规则**，前端必须二次确认。
- 当前库中规则版本为空，不存在历史字符串快照，**不做字符串兼容层**：`rules` 元素若不是对象 → 400，错误信息指向本文档。

**JOB_FAMILY 条目**

| 字段 | 类型 | 必填 | 约束 | 对应列 |
| --- | --- | --- | --- | --- |
| `family` | string | 是 | 1..32 字，快照内唯一 | `job_family_rules.family` |
| `parent` | string/null | 否 | 空或必须出现在同一快照的 `family` 集合中 | `parent_family` |
| `keywords` | string[] | 否 | ≤50 个，每个 1..32 字，快照内去重后保留 | `keywords`（JSON 数组） |
| `enabled` | boolean | 否 | 默认 `true` | `enabled` |

```json
{ "family": "互联网", "parent": null, "keywords": ["小程序", "前端"], "enabled": true }
```

**SKILL_ALIAS 条目**

| 字段 | 类型 | 必填 | 约束 | 对应列 |
| --- | --- | --- | --- | --- |
| `alias` | string | 是 | 1..64 字 | `alias` |
| `canonical` | string | 是 | 1..64 字 | `canonical_skill` |
| `enabled` | boolean | 否 | 默认 `true` | `enabled` |

```json
{ "alias": "JS", "canonical": "JavaScript", "enabled": true }
```

- `normalized_alias` 由服务端计算：`alias.trim().toLowerCase(Locale.ROOT)`。
  这与用户端现有查找完全一致（`ResumeMapper.findCanonicalSkill(tag.toLowerCase(ROOT))`），
  **不做标点/全角/空白折叠**——两边一旦分叉，别名就会查不到。
- 同一快照内 `normalized_alias` 唯一（重复 → 400，报第几条）。

### A2 rule_count 与 diff

- `rule_count` = `rules.length`（含 `enabled=false` 的条目，便于运营确认“停用了多少”）。
- diff 的规则键：JOB_FAMILY 用 `family`；SKILL_ALIAS 用 `normalized_alias`。
- diff 对比对象：同类型中 `version_no` 最大且小于当前版本的版本（即“上一版”）；无上一版则 `added` = 全部、`removed` = 空。
- 契约字段（保持字符串数组，便于前端直接渲染 chip）：
  - `added`：新增规则，展示 `family` 或 `alias→canonical`；
  - `removed`：移除规则，同格式。
- **扩展字段 `modified`**（契约未定义、向后兼容新增）：同键但内容变化，展示如下：
  - `互联网（keywords: 前端,小程序 → 前端,Vue）`
  - `js（JavaScript → ECMAScript）`
- 比较时 keywords 先排序再比，忽略条目内顺序差异。

### A3 发布时物化（让规则真正生效）

现状：发布只改 `rule_versions.status`，`job_family_rules` / `skill_alias_rules` 一直为空，
`ResumeMapper.findCanonicalSkill` 查不到任何数据 → 技能归一化实际未生效。

发布/回滚事务内按顺序执行：

1. `UPDATE <规则表> SET enabled = 0 WHERE version <> #{本版本version}` —— 停用其它版本行（不物理删除，保留回溯）；
2. 按 `snapshot.rules` 插入本版本行：
   - JOB_FAMILY → `job_family_rules (family, parent_family, keywords, version, version_no, enabled, rule_version_id)`
   - SKILL_ALIAS → `skill_alias_rules (canonical_skill, alias, normalized_alias, version, version_no, enabled, rule_version_id)`
3. 校验插入行数 = `rule_count`，不一致抛错回滚；
4. 更新 `rule_versions` 为 PUBLISHED（发布）或插入新 PUBLISHED 版本（回滚），并归档旧的 PUBLISHED。

- 回滚：复制目标版本的 snapshot → 生成新版本号 → 同样执行第 1-3 步 → 旧版本行被停用、新行生效。
- 任一步失败整体回滚，草稿仍是 DRAFT，返回 409/500。
- 运行时不需要改：查找逻辑已经是 `enabled=1 ORDER BY version_no DESC LIMIT 1`。

### A4 前端输入格式（行级表格 + CSV）

仍按类型分两个页签，草稿用行级表格编辑（每行一条规则，可增删、启用/停用）：

- JOB_FAMILY 列：`family` / `keywords`（分号分隔）/ `parent`（可选）/ `enabled`
- SKILL_ALIAS 列：`alias` / `canonical` / `enabled`
- 空行忽略；必填缺失提示“第 N 行…”，不提交；重名、长度、父族悬空仍由后端统一校验。
- 提交时前端拼成 schema v2 对象数组；已存在的草稿通过 `PATCH /admin/rules/versions/{id}` 整份覆盖保存，已发布版本不可改。
- CSV 导入导出：岗位族 `family,keywords,parent,enabled`；技能别名 `alias,canonical,enabled`；keywords 用分号分隔，enabled 用 1/0 或 true/false。CSV 只负责搬数据，导入后仍需提交才落库。

---

## B. 管理员账号写接口规则（admin.manage 扩展）

契约只定义了 `GET /admin/admins`，以下为扩展端点；不改表结构（`admin_users` + `admin_user_roles` 已够用）。

### B1 端点

| Method | Path | 权限 | 说明 |
| --- | --- | --- | --- |
| POST | `/admin/admins` | admin.manage | 创建管理员，201 |
| PATCH | `/admin/admins/{id}` | admin.manage | 修改显示名 / 角色 / 状态 |
| POST | `/admin/admins/{id}/password` | admin.manage | 重置口令 |
| DELETE | `/admin/admins/{id}` | admin.manage | 软删除（`deleted_at` + DISABLED） |
| GET | `/admin/roles` | admin.read | 角色选项（code/name/description/权限数），供前端下拉 |

### B2 字段与校验

- `email`：标准邮箱格式、≤255、**全局唯一（含已软删除账号）**，重复 → 409。创建后不可修改（身份与审计稳定性）。
- `display_name`：1..64 字。
- `password`：12..72 字符；至少包含大写字母/小写字母/数字/符号中的 **3 类**；不得含首尾空白；不得等于邮箱或显示名。BCrypt 存储；**永不回显、不写日志、不进审计**。
- `roles`：至少 1 个，取值只能来自 `{OPS_ADMIN, OPS_VIEWER, SECURITY_AUDITOR}`；多角色取并集权限。
- `status`：`ACTIVE` / `DISABLED`，创建默认 ACTIVE。
- 不接受 `mfa_*` 字段：MFA 只能由本人绑定或在账号安全中关闭，也可由其他管理员走 `/admin/admins/{id}/mfa/reset` 重置。

### B3 安全护栏（必须全部实现）

1. **不能禁用或删除自己**（否则会把自己锁在门外）。
2. **不能修改自己的角色**（显示名可以改）；避免自提权。
3. **系统始终保留至少 1 个 ACTIVE 的 OPS_ADMIN**：禁用、删除、改角色时校验，违反 → 409。
4. 禁用立即生效：拦截器每请求校验 `admin_users.status`，已覆盖，无需额外吊销。
5. 重置口令：清空 `failed_login_count`、`locked_until`；写审计。**实现时已补** `admin_sessions` + refresh 轮换：重置口令、禁用或删除账号会吊销该管理员全部会话，已签发的 access 令牌下一次请求即失效。
6. 软删除：`deleted_at = now`、`status = DISABLED`；`audit_logs.admin_id` 外键 `ON DELETE SET NULL` 不会触发（行未物理删除），历史审计仍可追溯。
7. 登录限流与失败锁定沿用现有 `AdminAuthService`（5 次失败锁 15 分钟）。

### B4 审计（与业务同事务）

| action | 触发 | meta（只记这些） |
| --- | --- | --- |
| `ADMIN_CREATE` | 创建 | `{email, roles}` |
| `ADMIN_UPDATE` | 改显示名/状态 | `{fields:[...], status:{from,to}}` |
| `ADMIN_ROLE_CHANGE` | 改角色 | `{from:[...], to:[...]}` |
| `ADMIN_PASSWORD_RESET` | 重置口令 | `{self:true/false}`（**不含口令**） |
| `ADMIN_DELETE` | 软删除 | `{email, roles}` |

resource_type = `ADMIN`，resource_id = 目标管理员 id。

### B5 状态码

- `201` 创建成功 → `AdminUserVO`
- `200` 修改/重置/删除 → `AdminUserVO`（删除返回被删账号的 VO，带 status=DISABLED）
- `400` 字段校验失败；`404` 账号不存在；`409` 邮箱重复 / 违反 B3 护栏 / 状态非法流转

### B6 前端交互

- 「管理员与角色」卡片增加：新建（邮箱/显示名/口令/角色多选）、编辑（显示名/角色/状态）、重置口令、删除（二次确认）。
- 自己那一行：角色选择、禁用、删除按钮禁用，仅显示名可改；页面提示“至少保留一个 ACTIVE 的 OPS_ADMIN”。
- 口令在提交前由前端做同样的复杂度校验，避免无谓请求。

---

## C. 实施顺序（每步都跑验证脚本 + 浏览器走查）

1. **C1 规则物化（P0）**：快照 v2 校验 → 发布/回滚物化 → diff 扩展 `modified` → 前端逐行输入 → 规则表从空变为可用。
2. **C2 管理员写接口（P1）**：B1 五个端点 + B3 护栏 + B4 审计 → 前端管理员管理。
3. **C3 收尾**：更新 openapi-admin 契约（补 auth refresh/logout 之外的新端点说明）、操作手册路径修正。

## D. 明确不做 / 后续状态

- ~~规则行级单条编辑接口~~：后续改为「整份快照 PATCH + 前端行级表格」，1.9.5 已实现（保留整体替换，避免单条接口的并发冲突）；
- ~~规则 CSV 导入导出~~：1.9.5 已实现（前端解析 CSV，后端仍按版本整体校验）；
- ~~MFA~~：已实现 TOTP 两步验证与重置接口，本期前端入口隐藏、后续版本启用；
- ~~refresh/logout、管理员令牌即时吊销~~（后续已实现：`admin_sessions` + refresh 轮换 + 会话校验）；
- ~~`wechatPush` / `autoRetry` / `manualReview` 三个开关接入运行时~~（后续已实现：通知前检查、失败解析自动重试调度、报告自动放行）。