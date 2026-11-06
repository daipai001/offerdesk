-- 管理端异步任务状态：公共岗位库重建、能力抽取重算。
-- 状态落库后，后端重启不会丢失任务记录；running_key 唯一约束用于阻止同类型任务并发启动。
CREATE TABLE IF NOT EXISTS admin_career_tasks (
    id VARCHAR(64) NOT NULL,
    type VARCHAR(32) NOT NULL COMMENT 'MARKET / EXTRACTION',
    status VARCHAR(16) NOT NULL COMMENT 'RUNNING / SUCCESS / FAILED',
    total INT UNSIGNED NOT NULL DEFAULT 0,
    processed INT UNSIGNED NOT NULL DEFAULT 0,
    succeeded INT UNSIGNED NOT NULL DEFAULT 0,
    failed INT UNSIGNED NOT NULL DEFAULT 0,
    message VARCHAR(255) NULL,
    admin_id BIGINT UNSIGNED NULL,
    running_key VARCHAR(32) NULL COMMENT 'RUNNING 时等于 type，结束后置 NULL',
    started_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    finished_at DATETIME(3) NULL,
    updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    PRIMARY KEY (id),
    UNIQUE KEY uk_admin_career_task_running (running_key),
    KEY idx_admin_career_task_status (status, type),
    KEY idx_admin_career_task_started (started_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
