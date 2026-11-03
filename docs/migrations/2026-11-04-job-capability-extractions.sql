-- 私人岗位能力抽取：把 job_requirements 归一后的能力映射单独落表。
-- 与公共 job_market_sample_capabilities 的区别：
--   - 本表带 user_id / job_id，可追溯到用户的具体岗位和要求项；
--   - 仅用户自己可见，注销时随用户数据删除；
--   - 公共库只保留去标识化后的聚合统计，不引用本表。

CREATE TABLE IF NOT EXISTS job_capability_extractions (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    user_id BIGINT UNSIGNED NOT NULL,
    job_id BIGINT UNSIGNED NOT NULL,
    requirement_id BIGINT UNSIGNED NULL,
    capability_id BIGINT UNSIGNED NOT NULL,
    importance TINYINT UNSIGNED NOT NULL DEFAULT 1 COMMENT '1 加分 / 3 必须',
    confidence DECIMAL(4,2) NOT NULL DEFAULT 0.80,
    source VARCHAR(16) NOT NULL DEFAULT 'RULE' COMMENT 'RULE / AI / MANUAL',
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    PRIMARY KEY (id),
    UNIQUE KEY uk_job_capability_requirement (job_id, requirement_id, capability_id),
    KEY idx_job_capability_user_job (user_id, job_id),
    KEY idx_job_capability_capability (capability_id),
    CONSTRAINT fk_job_capability_user FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE CASCADE,
    CONSTRAINT fk_job_capability_job FOREIGN KEY (job_id) REFERENCES jobs(id) ON DELETE CASCADE,
    CONSTRAINT fk_job_capability_requirement FOREIGN KEY (requirement_id) REFERENCES job_requirements(id) ON DELETE CASCADE,
    CONSTRAINT fk_job_capability_capability FOREIGN KEY (capability_id) REFERENCES capability_taxonomy(id) ON DELETE RESTRICT
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
