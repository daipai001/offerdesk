-- 迁移时间：2026-11-19
-- 背景：注销流程先删数据库再删文件，文件存储短暂故障时没有重试依据。
-- 本表作为文件清理 outbox：注销前登记 WAITING，数据库删除成功后置 READY，
-- 删除成功置 DONE，失败保留 READY/FAILED 并按 next_retry_at 重试。
-- 注意：本表不建物理外键。

SET NAMES utf8mb4;
USE offerdesk;

CREATE TABLE IF NOT EXISTS file_cleanup_tasks (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    user_id BIGINT UNSIGNED NOT NULL,
    storage_type VARCHAR(16) NOT NULL COMMENT 'export / resume / avatar',
    prefix VARCHAR(255) NOT NULL DEFAULT '' COMMENT '目录前缀；头像为空',
    status VARCHAR(16) NOT NULL DEFAULT 'WAITING' COMMENT 'WAITING / READY / DONE / FAILED',
    attempts INT UNSIGNED NOT NULL DEFAULT 0,
    last_error VARCHAR(255) NULL,
    next_retry_at DATETIME(3) NULL,
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    completed_at DATETIME(3) NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_file_cleanup_target (user_id, storage_type, prefix),
    KEY idx_file_cleanup_ready (status, next_retry_at, id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
