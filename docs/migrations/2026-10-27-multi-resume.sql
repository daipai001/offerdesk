-- 迁移时间：2026-10-27
-- 对应增量：docs/schema-v1.15-multi-resume.sql
-- 内容：新增 resumes 表，resume_items / resume_versions 增加 resume_id，
--       支持一个用户最多保存 3 份独立简历；版本默认值改为按简历维度唯一。

SET NAMES utf8mb4;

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

INSERT INTO resumes (user_id, name, is_current)
SELECT u.id, '我的简历', 1
FROM users u
WHERE (EXISTS (SELECT 1 FROM resume_items ri WHERE ri.user_id = u.id)
    OR EXISTS (SELECT 1 FROM resume_versions rv WHERE rv.user_id = u.id))
  AND NOT EXISTS (SELECT 1 FROM resumes r WHERE r.user_id = u.id);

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

ALTER TABLE resume_versions ADD COLUMN resume_id BIGINT UNSIGNED NULL AFTER user_id;

UPDATE resume_versions rv
SET rv.resume_id = (
  SELECT r.id FROM resumes r
  WHERE r.user_id = rv.user_id AND r.deleted_at IS NULL
  ORDER BY r.is_current DESC, r.id LIMIT 1
);

ALTER TABLE resume_versions MODIFY COLUMN resume_id BIGINT UNSIGNED NOT NULL;
-- 先补 user_id 单列索引：fk_rv_user 原本依赖 uk_user_name 作支撑索引，直接删会报错
ALTER TABLE resume_versions ADD KEY idx_user (user_id);
ALTER TABLE resume_versions DROP INDEX uk_user_name;
ALTER TABLE resume_versions ADD UNIQUE KEY uk_resume_name (resume_id, name);
ALTER TABLE resume_versions DROP INDEX uk_user_default;
ALTER TABLE resume_versions DROP COLUMN default_user_id;
ALTER TABLE resume_versions ADD COLUMN default_resume_id BIGINT UNSIGNED GENERATED ALWAYS AS (
  CASE WHEN is_default = 1 THEN resume_id ELSE NULL END
) STORED;
ALTER TABLE resume_versions ADD UNIQUE KEY uk_resume_default (default_resume_id);
ALTER TABLE resume_versions ADD CONSTRAINT fk_rv_resume FOREIGN KEY (resume_id, user_id)
  REFERENCES resumes (id, user_id);
