-- T2.5 公共岗位能力库：去标识化岗位样本、岗位标题簇、岗位能力统计。
-- 与用户私人 jobs/job_requirements 分离；公共表不存 user_id，也不存原始 JD 全文。

CREATE TABLE IF NOT EXISTS job_title_clusters (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    family_code VARCHAR(32) NOT NULL,
    direction_code VARCHAR(32) NULL COMMENT '细分方向；无法归类时留空，按职业大类兜底',
    cluster_key VARCHAR(320) NOT NULL,
    canonical_title VARCHAR(200) NOT NULL,
    sample_count INT UNSIGNED NOT NULL DEFAULT 0,
    confidence DECIMAL(5,4) NOT NULL DEFAULT 0,
    status VARCHAR(16) NOT NULL DEFAULT 'ACTIVE' COMMENT 'ACTIVE / PENDING / EXCLUDED',
    last_seen_at DATETIME(3) NULL,
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    PRIMARY KEY (id),
    UNIQUE KEY uk_job_title_cluster_key (cluster_key),
    KEY idx_job_title_cluster_direction (direction_code, status, sample_count),
    KEY idx_job_title_cluster_family (family_code, status),
    CONSTRAINT fk_job_title_cluster_family FOREIGN KEY (family_code) REFERENCES career_directions(code) ON DELETE RESTRICT,
    CONSTRAINT fk_job_title_cluster_direction FOREIGN KEY (direction_code) REFERENCES career_directions(code) ON DELETE RESTRICT,
    CONSTRAINT ck_job_title_cluster_status CHECK (status IN ('ACTIVE', 'PENDING', 'EXCLUDED'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE IF NOT EXISTS job_market_samples (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    cluster_id BIGINT UNSIGNED NOT NULL,
    source_hash CHAR(40) NOT NULL COMMENT '去重后的岗位指纹，不关联用户',
    normalized_title VARCHAR(200) NOT NULL,
    company VARCHAR(128) NULL,
    city VARCHAR(64) NULL,
    salary_range VARCHAR(64) NULL,
    family_code VARCHAR(32) NOT NULL,
    direction_code VARCHAR(32) NULL COMMENT '细分方向；无法归类时留空，按职业大类兜底',
    seniority VARCHAR(16) NOT NULL DEFAULT 'UNKNOWN',
    status VARCHAR(16) NOT NULL DEFAULT 'ACTIVE' COMMENT 'ACTIVE / EXCLUDED',
    first_seen_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    last_seen_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    PRIMARY KEY (id),
    UNIQUE KEY uk_job_market_source_hash (source_hash),
    KEY idx_job_market_cluster (cluster_id, status),
    KEY idx_job_market_direction (direction_code, status),
    CONSTRAINT fk_job_market_cluster FOREIGN KEY (cluster_id) REFERENCES job_title_clusters(id) ON DELETE CASCADE,
    CONSTRAINT ck_job_market_status CHECK (status IN ('ACTIVE', 'EXCLUDED'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE IF NOT EXISTS job_market_sample_capabilities (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    sample_id BIGINT UNSIGNED NOT NULL,
    capability_id BIGINT UNSIGNED NOT NULL,
    importance TINYINT UNSIGNED NOT NULL DEFAULT 1 COMMENT '1 加分 / 3 必须',
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    PRIMARY KEY (id),
    UNIQUE KEY uk_job_market_sample_capability (sample_id, capability_id),
    KEY idx_job_market_sample_capability (capability_id),
    CONSTRAINT fk_jmsc_sample FOREIGN KEY (sample_id) REFERENCES job_market_samples(id) ON DELETE CASCADE,
    CONSTRAINT fk_jmsc_capability FOREIGN KEY (capability_id) REFERENCES capability_taxonomy(id) ON DELETE RESTRICT
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE IF NOT EXISTS job_cluster_capabilities (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    cluster_id BIGINT UNSIGNED NOT NULL,
    capability_id BIGINT UNSIGNED NOT NULL,
    sample_count INT UNSIGNED NOT NULL DEFAULT 0,
    must_count INT UNSIGNED NOT NULL DEFAULT 0,
    frequency DECIMAL(6,4) NOT NULL DEFAULT 0,
    importance_avg DECIMAL(4,2) NOT NULL DEFAULT 0,
    tier VARCHAR(16) NOT NULL DEFAULT 'UNIQUE' COMMENT 'CORE / IMPORTANT / UNIQUE',
    updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    PRIMARY KEY (id),
    UNIQUE KEY uk_job_cluster_capability (cluster_id, capability_id),
    KEY idx_job_cluster_capability_tier (cluster_id, tier, frequency),
    CONSTRAINT fk_jcc_cluster FOREIGN KEY (cluster_id) REFERENCES job_title_clusters(id) ON DELETE CASCADE,
    CONSTRAINT fk_jcc_capability FOREIGN KEY (capability_id) REFERENCES capability_taxonomy(id) ON DELETE RESTRICT,
    CONSTRAINT ck_jcc_tier CHECK (tier IN ('CORE', 'IMPORTANT', 'UNIQUE'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

-- 管理端岗位能力库权限
INSERT IGNORE INTO admin_permissions (code, description) VALUES
    ('career.read', '查看岗位能力库/职业方向统计'),
    ('career.manage', '维护岗位标题簇、能力映射与公共统计');

INSERT IGNORE INTO admin_role_permissions (role_id, permission_id)
SELECT r.id, p.id
FROM admin_roles r
JOIN admin_permissions p ON p.code IN ('career.read', 'career.manage')
WHERE r.code = 'OPS_ADMIN';

INSERT IGNORE INTO admin_role_permissions (role_id, permission_id)
SELECT r.id, p.id
FROM admin_roles r
JOIN admin_permissions p ON p.code = 'career.read'
WHERE r.code = 'OPS_VIEWER';
