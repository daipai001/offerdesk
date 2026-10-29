# 管理端 · 用户模块（admin-users）规格

- 日期：2026-10-27
- 范围：让 21 个权限码真正生效 + 完成 admin-users 的 5 个接口 + 审计落库 + 前端用户管理页
- 契约依据：[openapi-admin-v1.9.yaml](file:///d:/项目/offerdesk/docs/planned/openapi-admin-v1.9.yaml)（UserSummary 983-1011、UserDetail 1013-1030、UserPage 1032-1043、AuditLog 1241-1269、ExportRequest 1288-1319、DeletionRequest 1338-1366）
- 表结构依据：[schema-v1.9-admin.sql](file:///d:/项目/offerdesk/docs/schema-v1.9-admin.sql)（users 297-305、audit_logs 319-330、exports 179-191、deletion_requests 194-213、权限种子 353-394）

## 1. 现状（已确认，不再重复探索）

- 管理端登录 / `/admin/me` / 独立 JWT / `/admin/**` 拦截器已验收；`AdminUserMapper.findRoleCodes/findPermissionCodes` 已实现但**尚未被使用**。
- 全仓**没有任何 audit_logs 写入代码**，审计表是空的。
- `RequestIdFilter` 已把 X-Request-Id 写入 `RequestContext`；IP 需从 `HttpServletRequest.getRemoteAddr()` 取（不引入新组件）。
- Jackson 全局 `SNAKE_CASE`（application.yml:28），VO 写 camelCase 即可。
- 通用游标工具 `common/paging/CursorCodec`（base64url `created_at|id`）。
- 游标查询风格抄 `user/mapper/ApplicationMapper.list`（`@Select("<script>")` + `(created_at,id)` 元组比较 + limit+1 判断下一页）。

## 2. 字段映射决策（写 VO 前先定死）

| 契约字段 | 取值 |
| --- | --- |
| `name` | `users.nickname`，为空返回 `""`，前端显示「未设置昵称」 |
| `openid_masked` | 前 4 + `****` + 后 4；openid 为 null 返回 `""` |
| `external_parse_consent` | `users.ai_consent`（null 视为 false） |
| `wechat_consent` | `EXISTS notification_consents (channel='WECHAT', status='GRANTED')` |
| `last_active_at` | `users.updated_at`（库里无专门列，注释说明；有活跃埋点后再换） |
| `pending_delete_at` | `users.purge_at` |
| `jobs_count` / `applications_count` | `jobs` / `applications` 子查询计数 |
| `resume_items_count`（仅详情） | `resume_items` 计数 |
| `recent_audit`（仅详情） | `audit_logs where user_id=?` 最近 5 条倒序 |
| `data_requests`（仅详情） | 该用户最近 10 条 exports + deletion_requests 合并倒序，`type` 区分 EXPORT/DELETION |

列表查询只做两个计数子查询（不含 resume_items_count）；一律 `users.deleted_at IS NULL`。

## 3. 权限地基（新增，先做）

1. 新增注解 `admin/security/AdminPermission.java`：`@Target(METHOD)`、`@Retention(RUNTIME)`、`String value()`（单权限码，例如 `user.read`）。
2. `AdminContext` 扩容：`+ roles List<String>`、`+ permissions Set<String>`、`hasPermission(code)`、`requirePermission(code)`（不存在抛 `FORBIDDEN`，提示「缺少权限：code」）。
3. `AdminAuthInterceptor` 认证通过后：查一次 roles + permissions 存入 context；`handler instanceof HandlerMethod` 时读 `@AdminPermission`，不满足 → 落 DENIED 审计 + 抛 403。
   - 每请求多 2 条 SQL，暂不加缓存（避免过度设计）。
   - DENIED 审计：`action=PERMISSION_DENIED`、`resource_type=ADMIN`、`resource_id=adminId`、`meta={required,path,method}`；`try/catch` 包裹（审计失败不能吞掉 403 本身）。

## 4. 审计写入组件（新增）

- `admin/mapper/AdminAuditMapper`：`insert` 到 audit_logs（user_id、admin_id、admin_role、actor_type、action、resource_type、resource_id、request_id、ip、result、meta）。
- `admin/service/AdminAuditService.log(action, resourceType, resourceId, result, metaMap, ip)`：adminId/roles 取自 `AdminContext`，request_id 取自 `RequestContext.currentRequestId()`，meta 用 ObjectMapper 序列化。
- 业务写操作（状态变更 / 工单创建）与审计**同事务**：审计失败即回滚（审计不可丢）。
- 角色字段取 roles 的第一项（`admin_role VARCHAR(32)` 单值）。

## 5. 接口行为（5 个）

### 5.1 GET /admin/users　权限 `user.read`
- 参数：`q`（LIKE 命中 nickname 或 openid）、`status`（枚举校验）、`consent`（EXTERNAL→`ai_consent=1`；WECHAT→授权 EXISTS）、`cursor`、`limit`（默认 20，1..100 校验）。
- 排序 `created_at DESC, id DESC`，游标 `(created_at,id)` 元组比较；查 `limit+1` 条判断下一页。
- `total`：同筛选条件（不含游标）COUNT。
- 返回 `UserPageVO{items,next_cursor,total}`。

### 5.2 GET /admin/users/{id}　权限 `user.read`
- 不存在或已逻辑删 → 404。
- 返回 UserSummary 全字段 + resume_items_count + disabled_reason + recent_audit + data_requests。

### 5.3 PATCH /admin/users/{id}/status　权限 `user.status`
- body：`status`（必填，ACTIVE|DISABLED）、`reason`（选填 ≤128）。
- 目标状态为 `PENDING_DELETE`/`DELETED` 的用户 → 409 ILLEGAL_TRANSITION（注销流程中不可禁用/启用）。
- 禁用：写 `status=DISABLED, disabled_at=now, disabled_reason, disabled_by_admin_id`；启用：清空三个 disabled_* 并置 ACTIVE。
- 幂等：重复设置同状态仍返回 200 并记审计（动作发生即记录）。
- 事务 + 审计 `action=USER_STATUS_UPDATE`，`meta={from,to,reason}`；返回 UserSummary。
- 与用户端联动：用户端 AuthInterceptor 已拒绝 DISABLED 用户（无需改动）。

### 5.4 POST /admin/users/{id}/exports　权限 `user.export` → 202
- 校验用户存在（404）；已有 PENDING/RUNNING 导出工单 → 409 DUPLICATE_RESOURCE「已有进行中的导出工单」。
- insert exports（user_id、scope='ALL'、format 默认 JSON、status='PENDING'、requested_by_admin_id）。
- 审计 `action=USER_EXPORT_CREATE`；返回 ExportRequestVO。

### 5.5 POST /admin/users/{id}/deletions　权限 `user.delete` → 201
- 校验用户存在（404）；已有 COOLING/PURGE_QUEUED 工单 → 409。
- 事务内：`UserMapper.lockById` 串行化 → insert deletion_requests（status='COOLING'、purge_at=now+7天）→ `updateDeletion` 同步 users.status=PENDING_DELETE、purge_at。
- 审计 `action=USER_DELETION_CREATE`；返回 DeletionRequestVO。
- 不提前清理（purge_user 存储过程已有双冷静期校验，本期不动）。

## 6. 文件清单

新增（后端）：

- `admin/security/AdminPermission.java`
- `admin/mapper/AdminAuditMapper.java`、`admin/service/AdminAuditService.java`
- `admin/mapper/AdminUsersMapper.java`（用户目录查询）、`admin/mapper/AdminDataRequestMapper.java`（exports/deletion_requests）
- `admin/entity/UserRowEntity.java`、`AuditLogEntity.java`、`ExportRowEntity.java`、`DeletionRowEntity.java`
- `admin/vo/UserSummaryVO.java`、`UserDetailVO.java`、`UserPageVO.java`、`AuditLogVO.java`、`UserDataRequestVO.java`、`ExportRequestVO.java`、`DeletionRequestVO.java`
- `admin/dto/UserStatusUpdateRequest.java`、`ExportCreateRequest.java`、`DeletionCreateRequest.java`
- `admin/service/AdminUsersService.java`、`admin/controller/AdminUsersController.java`

修改（后端）：

- `admin/security/AdminContext.java`、`admin/security/AdminAuthInterceptor.java`
- `admin/controller/AdminAuthController.java`（`/admin/me` 改用新 context，去掉重复查库）——仅当确有必要，优先不动

新增（前端）：

- `frontend/admin-web/src/api/users.js`
- `frontend/admin-web/src/views/UsersView.vue`

修改（前端）：

- `frontend/admin-web/src/router/index.js`（+ /users 路由）
- `frontend/admin-web/src/layouts/AppLayout.vue`（启用「用户管理」导航）

## 7. 验证步骤

1. 编译：先 `[Console]::OutputEncoding = [System.Text.Encoding]::GetEncoding(936)`，再 `mvn -q -DskipTests compile`（cwd=backend）。
2. 重启后端：`java -cp "d:\项目\offerdesk\backend\target\classes;$env:TEMP\od_cp.txt 里的依赖" com.offerdesk.OfferDeskApplication --spring.profiles.active=local`（绕过 Maven fork，中文路径问题）。
3. 回归已验收的边界：`%TEMP%\odwork\verify-admin.ps1`（8 项）+ `user-smoke.ps1`（4 项，先设 `$env:OD_USER_SECRET`）。
4. 新增 `verify-admin-users.ps1`（放 `%TEMP%\odwork`）：
   - ops 登录 → GET /admin/users 200 且含 items；GET /admin/users/{id} 200；
   - 小程序 token 打 /admin/users → 401；无 token → 401；
   - PATCH status DISABLED → 200，随后该用户小程序 token 打 /api/v1/me → 401（被拒）；
   - PATCH 回 ACTIVE → 200 恢复原状；
   - POST exports → 202；POST deletions → 201；
   - 收尾用本地 MySQL 客户端（账号/口令通过命令行或环境变量输入，不要写进仓库）恢复测试数据：users.status=ACTIVE、purge_at=NULL、删除测试工单行。
5. 前端：`npm run build` 通过；浏览器（5173）走一遍列表 → 详情 → 禁用/启用 → 导出/删除按钮，权限码驱动的按钮可见性正常。

## 8. 不做的事（防蔓延）

- 不做权限缓存、不做 MFA、不做 `/admin/auth/refresh|logout`（契约有但属 auth 模块后续）。
- 不实现其它 7 个模块（parses/matches/rules/audit/requests/settings/overview 后续按同一配方推进）。
- 不改动用户端任何接口与存储过程。
- 前端只做用户管理一页，不做全局组件库改造。