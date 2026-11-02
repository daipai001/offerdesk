-- 职业方向反馈：用户对某个方向的兴趣与验证状态。
-- 只保存用户自己的反馈，不进入公共岗位能力库，也不影响其他用户的方向结论。

CREATE TABLE IF NOT EXISTS career_direction_feedback (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    user_id BIGINT UNSIGNED NOT NULL,
    direction_code VARCHAR(32) NOT NULL,
    feedback VARCHAR(16) NOT NULL COMMENT 'INTERESTED / NOT_INTERESTED / APPLIED',
    note VARCHAR(255) NULL,
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    PRIMARY KEY (id),
    UNIQUE KEY uk_career_feedback_user_direction (user_id, direction_code),
    KEY idx_career_feedback_direction (direction_code, feedback),
    CONSTRAINT fk_career_feedback_user FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE CASCADE,
    CONSTRAINT fk_career_feedback_direction FOREIGN KEY (direction_code) REFERENCES career_directions(code) ON DELETE CASCADE,
    CONSTRAINT ck_career_feedback_value CHECK (feedback IN ('INTERESTED', 'NOT_INTERESTED', 'APPLIED'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
