# 任务清单 · admin-users 模块

> 规格：[spec.md](file:///d:/项目/offerdesk/docs/planned/spec/admin-users-module/spec.md)　执行顺序即依赖顺序，每完成一项立即验证。

## T1 权限地基（先做，否则权限码是装饰）

- [x] 新增 `admin/security/AdminPermission.java` 注解（METHOD、RUNTIME、`String value()`）
- [x] `AdminContext` 扩容 roles/permissions + `hasPermission`/`requirePermission`
- [x] `AdminAuthInterceptor`：认证后查 roles+permissions 入 context；`HandlerMethod` 上读注解并强制校验；不满足 → 403 + DENIED 审计（try/catch 包裹）
- 验证：`mvn -q -DskipTests compile` 通过（OPS_VIEWER 实测 403 + DENIED 落库，见 T5）

## T2 审计写入组件

- [x] `admin/mapper/AdminAuditMapper.java`（insert audit_logs）
- [x] `admin/service/AdminAuditService.java`（从 AdminContext/RequestContext 取值，meta 用 ObjectMapper）
- 验证：编译通过；DENIED 审计逻辑复用同一 mapper（实测 DENIED 行写入成功）

## T3 users 只读接口

- [x] `admin/entity/UserRowEntity.java`、`AuditLogEntity.java`
- [x] `admin/mapper/AdminUsersMapper.java`：list（q/status/consent + 游标 + limit+1）、count、findById（含 resume_items_count、disabled_reason）、recentAudit
- [x] VO：`UserSummaryVO`、`UserPageVO`、`UserDetailVO`、`AuditLogVO`、`UserDataRequestVO`
- [x] `admin/service/AdminUsersService.java`：list / detail（组装 recent_audit + data_requests）
- [x] `admin/controller/AdminUsersController.java`：GET /admin/users、GET /admin/users/{id}（`@AdminPermission("user.read")`）
- 验证：脚本实测 200/筛选 200/非法 status 400/404/无 token 401/小程序 token 401

## T4 users 写接口

- [x] `admin/mapper/AdminDataRequestMapper.java`：exports / deletion_requests 的 insert、查活跃工单、按用户列最近工单
- [x] entity：`ExportRowEntity`、`DeletionRowEntity`
- [x] VO：`ExportRequestVO`、`DeletionRequestVO`；DTO：`UserStatusUpdateRequest`、`ExportCreateRequest`、`DeletionCreateRequest`
- [x] Service：updateStatus（409 规则 + 审计）、createExport（409 重复 + 审计）、createDeletion（lockById + 双写 purge_at + 审计），均事务
- [x] Controller：PATCH status、POST exports、POST deletions（各自权限码）
- 验证：禁用→小程序 /api/v1/me 被拒 401→恢复 200；导出 202/重复 409；删除 201/重复 409/冷静期用户状态冻结 409

## T5 后端整体回归

- [x] `verify-admin.ps1` 8 项全过（认证边界未被破坏）
- [x] `user-smoke.ps1` 4 项全过（用户端无回归）
- [x] 测试数据收尾清理（mysql 恢复 status/purge_at、删测试工单，脚本内自动完成）

## T6 前端用户管理页

- [x] `frontend/admin-web/src/api/users.js`（复用 client.js 解包）
- [x] `frontend/admin-web/src/views/UsersView.vue`：筛选（q/status/consent）+ 列表 + 加载更多 + 详情抽屉（计数/审计/工单）+ 操作按钮按权限码显隐
- [x] 路由 `/users` + 侧栏「用户管理」启用
- 验证：`npm run build` 通过；浏览器只读走查通过（列表 5 行 + 筛选区 + 详情抽屉三个区块 + 三个操作按钮均按预期渲染，控制台无错误）

## 验收口径

- 21 个权限码中 `user.read/user.status/user.export/user.delete` 四个真正生效（无权限管理员访问返回 403 且落 DENIED 审计）
- 管理端不返回简历/JD/模型原文（本模块所有 VO 逐字段核对：只有脱敏 openid、计数、工单与审计元数据）
- 5 个接口行为与契约一致（字段名、状态码、枚举值）