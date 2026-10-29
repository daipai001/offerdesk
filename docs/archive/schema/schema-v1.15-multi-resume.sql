-- OfferDesk v1.15 数据库增量（在 schema-v1.14-job-decision-merge.sql 之后执行）
-- 目标：MySQL 8.0.16+
-- 多简历：一个用户最多保存 3 份独立简历（切换使用），每份简历有自己的能力条目和版本历史。
-- 如果已经执行过 docs/migrations/2026-10-27-multi-resume.sql，请不要重复执行本文件。

SET NAMES utf8mb4;

-- 1. 简历主表
-- active_user_id / current_user_id 是生成列：
--   active_user_id 只在未删除时等于 user_id，配合 name 做「同名简历唯一」；
--   current_user_id 只在 is_current=1 时等于 user_id，保证一个用户同时只有一份当前简历。
CREATE TABLE resumes (
  id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  user_id BIGINT UNSIGNED NOT NULL,
  name VARCHAR(40) NOT NULL COMMENT '简历名称，用户内唯一',
  is_current TINYINT(1) NOT NULL DEFAULT '0' COMMENT '是否为当前正在编辑/匹配的简历',
  created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
  deleted_at DATETIME(3) DEFAULT NULL,
  active_user_id BIGINT UNSIGNED GENERATED ALWAYS AS (
    CASE WHEN deleted_at IS NULL THEN user_id ELSE NULL END
  ) STORED,
  current_user_id BIGINT UNSIGNED GENERATED ALWAYS AS (
    CASE WHEN is_current = 1 THEN user_id ELSE NULL END
  ) STORED,
  PRIMARY KEY (id),
  UNIQUE KEY uk_id_user (id, user_id),
  UNIQUE KEY uk_user_name_active (active_user_id, name),
  UNIQUE KEY uk_user_current (current_user_id),
  CONSTRAINT fk_resume_user FOREIGN KEY (user_id) REFERENCES users (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci
  COMMENT='用户简历，最多 3 份，删除为软删';

-- 2. 存量数据：已有能力条目或版本的用户，先归入一份「我的简历」并设为当前
INSERT INTO resumes (user_id, name, is_current)
SELECT u.id, '我的简历', 1
FROM users u
WHERE (EXISTS (SELECT 1 FROM resume_items ri WHERE ri.user_id = u.id)
    OR EXISTS (SELECT 1 FROM resume_versions rv WHERE rv.user_id = u.id))
  AND NOT EXISTS (SELECT 1 FROM resumes r WHERE r.user_id = u.id);

-- 3. 能力条目挂到简历上
ALTER TABLE resume_items ADD COLUMN resume_id BIGINT UNSIGNED NULL AFTER user_id;

UPDATE resume_items ri
SET ri.resume_id = (
  SELECT r.id FROM resumes r
  WHERE r.user_id = ri.user_id AND r.deleted_at IS NULL
  ORDER BY r.is_current DESC, r.id LIMIT 1
);

ALTER TABLE resume_items MODIFY COLUMN resume_id BIGINT UNSIGNED NOT NULL;
ALTER TABLE resume_items ADD KEY idx_resume_cat (resume_id, category, updated_at DESC);
ALTER TABLE resume_items ADD CONSTRAINT fk_ri_resume FOREIGN KEY (resume_id, user_id)
  REFERENCES resumes (id, user_id);

-- 4. 版本快照挂到简历上；默认版本改为「每份简历各自一个默认版本」
ALTER TABLE resume_versions ADD COLUMN resume_id BIGINT UNSIGNED NULL AFTER user_id;

UPDATE resume_versions rv
SET rv.resume_id = (
  SELECT r.id FROM resumes r
  WHERE r.user_id = rv.user_id AND r.deleted_at IS NULL
  ORDER BY r.is_current DESC, r.id LIMIT 1
);

ALTER TABLE resume_versions MODIFY COLUMN resume_id BIGINT UNSIGNED NOT NULL;
-- 先补一个只含 user_id 的索引：fk_rv_user 依赖 uk_user_name 作为支撑索引，
-- 直接删会报「needed in a foreign key constraint」。
ALTER TABLE resume_versions ADD KEY idx_user (user_id);
-- 版本名从「用户内唯一」改为「同一份简历内唯一」
ALTER TABLE resume_versions DROP INDEX uk_user_name;
ALTER TABLE resume_versions ADD UNIQUE KEY uk_resume_name (resume_id, name);
-- 默认版本唯一性同样按简历维度
ALTER TABLE resume_versions DROP INDEX uk_user_default;
ALTER TABLE resume_versions DROP COLUMN default_user_id;
ALTER TABLE resume_versions ADD COLUMN default_resume_id BIGINT UNSIGNED GENERATED ALWAYS AS (
  CASE WHEN is_default = 1 THEN resume_id ELSE NULL END
) STORED;
ALTER TABLE resume_versions ADD UNIQUE KEY uk_resume_default (default_resume_id);
ALTER TABLE resume_versions ADD CONSTRAINT fk_rv_resume FOREIGN KEY (resume_id, user_id)
  REFERENCES resumes (id, user_id);
