-- 职业方向模块基础字典：方向、能力、能力别名、方向-能力基线。
-- 本迁移只建表，不写入业务数据；基线数据由 manual/seed-career-baseline.sql 维护。

CREATE TABLE IF NOT EXISTS career_directions (
    code VARCHAR(32) NOT NULL,
    name VARCHAR(64) NOT NULL,
    parent_code VARCHAR(32) NULL,
    description VARCHAR(255) NULL,
    sort_no INT NOT NULL DEFAULT 100,
    enabled TINYINT(1) NOT NULL DEFAULT 1,
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    PRIMARY KEY (code),
    KEY idx_career_direction_enabled (enabled, sort_no),
    CONSTRAINT fk_career_direction_parent FOREIGN KEY (parent_code) REFERENCES career_directions(code) ON DELETE SET NULL,
    CONSTRAINT ck_career_direction_enabled CHECK (enabled IN (0, 1))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE IF NOT EXISTS capability_taxonomy (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    code VARCHAR(64) NOT NULL,
    name VARCHAR(64) NOT NULL,
    category VARCHAR(24) NOT NULL DEFAULT 'TECH',
    parent_id BIGINT UNSIGNED NULL,
    enabled TINYINT(1) NOT NULL DEFAULT 1,
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    PRIMARY KEY (id),
    UNIQUE KEY uk_capability_code (code),
    KEY idx_capability_category (category, enabled),
    CONSTRAINT fk_capability_parent FOREIGN KEY (parent_id) REFERENCES capability_taxonomy(id) ON DELETE SET NULL,
    CONSTRAINT ck_capability_enabled CHECK (enabled IN (0, 1))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE IF NOT EXISTS capability_aliases (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    capability_id BIGINT UNSIGNED NOT NULL,
    alias VARCHAR(128) NOT NULL,
    normalized_alias VARCHAR(128) NOT NULL,
    enabled TINYINT(1) NOT NULL DEFAULT 1,
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    PRIMARY KEY (id),
    UNIQUE KEY uk_capability_alias (normalized_alias),
    KEY idx_capability_alias_capability (capability_id, enabled),
    CONSTRAINT fk_capability_alias FOREIGN KEY (capability_id) REFERENCES capability_taxonomy(id) ON DELETE CASCADE,
    CONSTRAINT ck_capability_alias_enabled CHECK (enabled IN (0, 1))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE IF NOT EXISTS direction_capabilities (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    direction_code VARCHAR(32) NOT NULL,
    capability_id BIGINT UNSIGNED NOT NULL,
    tier VARCHAR(16) NOT NULL COMMENT 'CORE / IMPORTANT / UNIQUE',
    weight DECIMAL(4,2) NOT NULL DEFAULT 1.00,
    seniority VARCHAR(16) NOT NULL DEFAULT 'ALL' COMMENT 'JUNIOR / MID / SENIOR / ALL',
    source VARCHAR(16) NOT NULL DEFAULT 'BASELINE' COMMENT 'BASELINE / OBSERVED',
    sort_no INT NOT NULL DEFAULT 100,
    enabled TINYINT(1) NOT NULL DEFAULT 1,
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    PRIMARY KEY (id),
    UNIQUE KEY uk_direction_capability (direction_code, capability_id, seniority, source),
    KEY idx_direction_capability (direction_code, enabled, tier, sort_no),
    KEY idx_direction_capability_capability (capability_id),
    CONSTRAINT fk_direction_capability_direction FOREIGN KEY (direction_code) REFERENCES career_directions(code) ON DELETE CASCADE,
    CONSTRAINT fk_direction_capability_capability FOREIGN KEY (capability_id) REFERENCES capability_taxonomy(id) ON DELETE CASCADE,
    CONSTRAINT ck_direction_capability_tier CHECK (tier IN ('CORE', 'IMPORTANT', 'UNIQUE')),
    CONSTRAINT ck_direction_capability_source CHECK (source IN ('BASELINE', 'OBSERVED')),
    CONSTRAINT ck_direction_capability_enabled CHECK (enabled IN (0, 1))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
