-- 管理端 AI 助手：新增独立权限 assistant.use。
-- 只给运营管理员和运营只读；安全审计角色不参与业务解读。
-- 该权限不加入 AdminPermissions.MFA_REQUIRED，未绑定 MFA 时仍可使用只读诊断；
-- 底层解析/匹配/总览仍分别校验 parse.read / match.read / user.read。

INSERT IGNORE INTO admin_permissions (code, description) VALUES
  ('assistant.use', '使用管理端 AI 助手');

INSERT IGNORE INTO admin_role_permissions (role_id, permission_id)
SELECT r.id, p.id
FROM admin_roles r
CROSS JOIN admin_permissions p
WHERE r.code IN ('OPS_ADMIN', 'OPS_VIEWER')
  AND p.code = 'assistant.use';
