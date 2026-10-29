-- OfferDesk 管理端：第一个管理员账号（一次性初始化模板）
--
-- 使用方式：
--   1. 复制本文件为 2026-10-27-admin-bootstrap.sql（真实文件已被 .gitignore 忽略）；
--   2. 把 @admin_email / @admin_hash / @admin_name 换成自己的值；
--      @admin_hash 必须是 BCrypt(cost >= 10) 哈希，不能写明文口令；
--   3. 只在还没有任何管理员时手工执行一次，执行后删除本地生成的文件。
--
-- 生成 BCrypt 哈希：使用后端同款的 BCryptPasswordEncoder，或可信的 bcrypt 工具。
-- 不要把真实口令、口令哈希或生产账号提交到仓库。
--
-- 执行方式（示例）：
--   mysql -h 127.0.0.1 -u root -p --database=offerdesk < docs/migrations/manual/2026-10-27-admin-bootstrap.sql
--
-- 幂等性：两条 INSERT 都用 NOT EXISTS 保护，重复执行不会产生第二个同名管理员或重复角色绑定。

SET @admin_email = 'ops@example.com';
SET @admin_hash = '$2a$10$REPLACE_WITH_BCRYPT_HASH';
SET @admin_name = '运营管理员';

INSERT INTO admin_users (email, password_hash, display_name, status)
SELECT @admin_email, @admin_hash, @admin_name, 'ACTIVE'
WHERE NOT EXISTS (SELECT 1 FROM admin_users WHERE email = @admin_email);

-- 授予 OPS_ADMIN（含查看、审核、规则发布与危险操作）。
-- 角色本身由 schema-v1.9-admin.sql 第 6 节的种子写入，这里只做绑定。
INSERT INTO admin_user_roles (admin_id, role_id)
SELECT a.id, r.id
FROM admin_users a
JOIN admin_roles r ON r.code = 'OPS_ADMIN'
WHERE a.email = @admin_email
  AND NOT EXISTS (
      SELECT 1 FROM admin_user_roles ur
      WHERE ur.admin_id = a.id AND ur.role_id = r.id
  );

-- 执行后自检：应输出一行 @admin_email / ACTIVE / OPS_ADMIN
SELECT a.id,
       a.email,
       a.display_name,
       a.status,
       GROUP_CONCAT(r.code ORDER BY r.code) AS roles,
       (SELECT COUNT(*) FROM admin_permissions p
        JOIN admin_role_permissions rp ON rp.permission_id = p.id
        JOIN admin_user_roles ur ON ur.role_id = rp.role_id
        WHERE ur.admin_id = a.id) AS permission_count
FROM admin_users a
LEFT JOIN admin_user_roles ur ON ur.admin_id = a.id
LEFT JOIN admin_roles r ON r.id = ur.role_id
WHERE a.email = @admin_email
GROUP BY a.id, a.email, a.display_name, a.status;
