-- 职业方向转化事件：只用于产品漏斗统计，不进入公共岗位能力库。
-- 事件带 user_id / job_id / direction_code，注销时随用户删除；岗位/方向删除时置空。

CREATE TABLE IF NOT EXISTS career_events (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    user_id BIGINT UNSIGNED NOT NULL,
    event_type VARCHAR(32) NOT NULL,
    direction_code VARCHAR(32) NULL,
    job_id BIGINT UNSIGNED NULL,
    source VARCHAR(16) NOT NULL DEFAULT 'CAREER',
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    PRIMARY KEY (id),
    KEY idx_career_events_type_time (event_type, created_at),
    KEY idx_career_events_direction_time (direction_code, event_type, created_at),
    KEY idx_career_events_user_time (user_id, created_at),
    CONSTRAINT fk_career_event_user FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE CASCADE,
    CONSTRAINT fk_career_event_direction FOREIGN KEY (direction_code) REFERENCES career_directions(code) ON DELETE SET NULL,
    CONSTRAINT fk_career_event_job FOREIGN KEY (job_id) REFERENCES jobs(id) ON DELETE SET NULL
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
