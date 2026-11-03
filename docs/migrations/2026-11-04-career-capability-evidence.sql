-- 用户能力证据与人工修正。
--
-- user_capability_snapshots：当前简历的指纹，只有简历内容变化时才重算 evidence；
-- user_capability_evidence：按能力聚合后的证据快照，只保存来源类型和置信度，不保存简历原文；
-- user_capability_overrides：用户对能力的确认/排除，优先于自动抽取结果。

CREATE TABLE IF NOT EXISTS user_capability_snapshots (
    user_id BIGINT UNSIGNED NOT NULL,
    resume_id BIGINT UNSIGNED NULL,
    fingerprint CHAR(64) NOT NULL,
    updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    PRIMARY KEY (user_id),
    CONSTRAINT fk_capability_snapshot_user FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE CASCADE,
    CONSTRAINT fk_capability_snapshot_resume FOREIGN KEY (resume_id) REFERENCES resumes(id) ON DELETE SET NULL
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE IF NOT EXISTS user_capability_evidence (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    user_id BIGINT UNSIGNED NOT NULL,
    capability_id BIGINT UNSIGNED NOT NULL,
    evidence_level VARCHAR(16) NOT NULL COMMENT 'STRONG / MEDIUM / CONFIRMED',
    confidence DECIMAL(4,2) NOT NULL DEFAULT 0,
    evidence_count INT UNSIGNED NOT NULL DEFAULT 0,
    sources VARCHAR(255) NULL COMMENT '项目,实习,技能清单等来源，逗号分隔',
    last_used_at DATETIME(3) NULL,
    source_fingerprint CHAR(64) NOT NULL,
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    PRIMARY KEY (id),
    UNIQUE KEY uk_user_capability_evidence (user_id, capability_id),
    KEY idx_user_capability_evidence_fingerprint (user_id, source_fingerprint),
    CONSTRAINT fk_user_capability_evidence_user FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE CASCADE,
    CONSTRAINT fk_user_capability_evidence_capability FOREIGN KEY (capability_id) REFERENCES capability_taxonomy(id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE IF NOT EXISTS user_capability_overrides (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    user_id BIGINT UNSIGNED NOT NULL,
    capability_id BIGINT UNSIGNED NOT NULL,
    action VARCHAR(16) NOT NULL COMMENT 'CONFIRM / EXCLUDE',
    note VARCHAR(255) NULL,
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    PRIMARY KEY (id),
    UNIQUE KEY uk_user_capability_override (user_id, capability_id),
    CONSTRAINT fk_user_capability_override_user FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE CASCADE,
    CONSTRAINT fk_user_capability_override_capability FOREIGN KEY (capability_id) REFERENCES capability_taxonomy(id) ON DELETE CASCADE,
    CONSTRAINT ck_user_capability_override_action CHECK (action IN ('CONFIRM', 'EXCLUDE'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
