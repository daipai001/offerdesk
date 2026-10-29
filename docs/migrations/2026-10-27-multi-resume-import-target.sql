-- 迁移时间：2026-10-27
-- 关联增量：docs/migrations/2026-10-27-multi-resume.sql
-- 内容：resume_imports 记录上传时的目标简历，避免确认导入时因切换当前简历写错位置。
-- 兼容旧数据：已存在的导入工单回填到当前简历；没有活跃简历的工单保留 NULL，
-- 确认时仍回退到当前简历，新上传的工单一定会写入 resume_id。

SET NAMES utf8mb4;

ALTER TABLE resume_imports
  ADD COLUMN resume_id BIGINT UNSIGNED NULL AFTER user_id;

UPDATE resume_imports ri
JOIN resumes r
  ON r.user_id = ri.user_id
 AND r.deleted_at IS NULL
 AND r.is_current = 1
SET ri.resume_id = r.id
WHERE ri.resume_id IS NULL;

ALTER TABLE resume_imports
  ADD KEY idx_import_resume (resume_id, user_id),
  ADD CONSTRAINT fk_import_resume FOREIGN KEY (resume_id, user_id)
    REFERENCES resumes (id, user_id);
