-- 迁移时间：2026-10-26
-- 对应增量：docs/schema-v1.14-job-decision-merge.sql
-- 内容：把 jobs.decision 的历史 UNDECIDED 并入 STASHED，并把默认值改为 STASHED。

SET NAMES utf8mb4;

UPDATE jobs
SET decision = 'STASHED',
    stash_at = COALESCE(stash_at, updated_at),
    updated_at = CURRENT_TIMESTAMP(3)
WHERE decision = 'UNDECIDED';

ALTER TABLE jobs
  MODIFY COLUMN decision VARCHAR(12) NOT NULL DEFAULT 'STASHED'
  COMMENT 'STASHED / APPLIED / ABANDONED';
