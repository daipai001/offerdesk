-- OfferDesk 用户画像迁移
-- 目标：MySQL 8.0.16+
-- user_profiles：把匹配需要的经验年限、学历、目标城市、期望薪资、目标岗位族、职级结构化保存。
-- 技能画像不落表，由 resume_items.skill_tags 实时聚合。

SET NAMES utf8mb4;

CREATE TABLE IF NOT EXISTS user_profiles (
  user_id BIGINT UNSIGNED NOT NULL,
  years_experience DECIMAL(4,1) NULL COMMENT '累计工作年限',
  highest_degree VARCHAR(16) NULL COMMENT 'ASSOCIATE / BACHELOR / MASTER / DOCTOR',
  target_cities JSON NULL COMMENT '目标城市数组',
  expected_salary VARCHAR(64) NULL COMMENT '期望薪资，自由文本',
  target_families JSON NULL COMMENT '目标岗位族数组',
  seniority VARCHAR(16) NULL COMMENT 'JUNIOR / MID / SENIOR / LEAD',
  created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
  PRIMARY KEY (user_id),
  CONSTRAINT fk_profile_user FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE CASCADE,
  CONSTRAINT ck_profile_degree CHECK (highest_degree IS NULL
    OR highest_degree IN ('ASSOCIATE', 'BACHELOR', 'MASTER', 'DOCTOR')),
  CONSTRAINT ck_profile_seniority CHECK (seniority IS NULL
    OR seniority IN ('JUNIOR', 'MID', 'SENIOR', 'LEAD')),
  CONSTRAINT ck_profile_years CHECK (years_experience IS NULL
    OR (years_experience >= 0 AND years_experience <= 60))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
