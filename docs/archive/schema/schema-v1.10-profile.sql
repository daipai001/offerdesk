-- OfferDesk v1.10 数据库增量（在 schema-v1.9-admin.sql 之后执行）
-- 目标：MySQL 8.0.16+
-- 包含：解析脱敏设置、订阅消息推送时间、用户画像表。
-- 如果已经执行过 docs/migrations 下的同名增量，请不要重复执行本文件。

SET NAMES utf8mb4;

-- 1. 用户解析脱敏设置：默认开启
ALTER TABLE users
  ADD COLUMN desensitize_before_parse TINYINT(1) NOT NULL DEFAULT 1
    COMMENT '解析前是否脱敏：1 开启，0 关闭' AFTER city;

-- 2. 待办微信推送时间：NULL 表示未推送
ALTER TABLE follow_up_tasks
  ADD COLUMN notified_at DATETIME(3) NULL
    COMMENT '微信订阅消息发送时间；NULL 表示未推送' AFTER snooze_count;

CREATE INDEX idx_task_notify ON follow_up_tasks (status, plan_at, notified_at);

-- 3. 用户画像：匹配门槛与偏好使用的结构化字段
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
