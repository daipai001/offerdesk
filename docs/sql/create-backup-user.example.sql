-- 生产专用备份账号示例（请替换密码后由 DBA 执行一次）。
-- 不要把 root 账号用于日常备份；密码应通过密钥管理注入，不要提交真实值。
--
-- 执行后设置：
--   DB_BACKUP_USER=offerdesk_backup
--   DB_BACKUP_PASSWORD=<同一个强密码>
--   DB_BACKUP_DISABLE_SSL=false   -- MySQL 已启用 TLS 时
--
-- mysqldump 需要的权限：SELECT / SHOW VIEW / TRIGGER / EVENT / LOCK TABLES；
-- --routines 还需要 SHOW_ROUTINE，--no-tablespaces 下 PROCESS 仅用于兼容部分版本。

CREATE USER IF NOT EXISTS 'offerdesk_backup'@'%' IDENTIFIED BY '<replace-with-strong-password>';
GRANT SELECT, SHOW VIEW, TRIGGER, EVENT, LOCK TABLES ON `offerdesk`.* TO 'offerdesk_backup'@'%';
GRANT PROCESS, SHOW_ROUTINE ON *.* TO 'offerdesk_backup'@'%';
FLUSH PRIVILEGES;
