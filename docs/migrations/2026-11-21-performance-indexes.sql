-- 迁移时间：2026-11-21
-- 目的：补齐高频列表/扫描的索引；按索引名判断，重复执行也不会报错。
-- 只加索引，不改数据。

SET NAMES utf8mb4;
USE offerdesk;

DROP PROCEDURE IF EXISTS add_index_if_missing_20261121;

DELIMITER $$
CREATE PROCEDURE add_index_if_missing_20261121(
    IN p_table VARCHAR(64),
    IN p_index VARCHAR(64),
    IN p_ddl VARCHAR(512)
)
BEGIN
    IF NOT EXISTS (
        SELECT 1 FROM information_schema.statistics
        WHERE table_schema = DATABASE()
          AND table_name = p_table
          AND index_name = p_index
    ) THEN
        SET @ddl = p_ddl;
        PREPARE stmt FROM @ddl;
        EXECUTE stmt;
        DEALLOCATE PREPARE stmt;
    END IF;
END$$
DELIMITER ;

CALL add_index_if_missing_20261121('users', 'idx_users_created_id',
    'ALTER TABLE users ADD INDEX idx_users_created_id (created_at, id)');
CALL add_index_if_missing_20261121('career_events', 'idx_career_events_created_id',
    'ALTER TABLE career_events ADD INDEX idx_career_events_created_id (created_at, id)');
CALL add_index_if_missing_20261121('jobs', 'idx_jobs_user_updated',
    'ALTER TABLE jobs ADD INDEX idx_jobs_user_updated (user_id, updated_at, id)');
CALL add_index_if_missing_20261121('applications', 'idx_app_user_status_time',
    'ALTER TABLE applications ADD INDEX idx_app_user_status_time (user_id, status_changed_at, applied_at)');
CALL add_index_if_missing_20261121('exports', 'idx_exports_user_created',
    'ALTER TABLE exports ADD INDEX idx_exports_user_created (user_id, created_at, id)');
CALL add_index_if_missing_20261121('admin_career_tasks', 'idx_admin_career_tasks_finished',
    'ALTER TABLE admin_career_tasks ADD INDEX idx_admin_career_tasks_finished (finished_at)');

DROP PROCEDURE IF EXISTS add_index_if_missing_20261121;
