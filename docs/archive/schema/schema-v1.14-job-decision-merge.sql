-- OfferDesk v1.14 数据库增量（在 schema-v1.13-immediate-account-deletion.sql 之后执行）
-- 目标：MySQL 8.0.16+
-- 岗位决策合并：删除「待评估」状态，新建岗位默认即为「暂存」。
-- 状态收敛为 STASHED（暂存岗）/ APPLIED（已投岗）/ ABANDONED（放弃岗）三种。
-- 如果已经执行过 docs/migrations/2026-10-26-job-decision-merge.sql，请不要重复执行本文件。

SET NAMES utf8mb4;

-- 1. 存量数据：把历史 UNDECIDED 岗位并入暂存，并补上暂存时间
UPDATE jobs
SET decision = 'STASHED',
    stash_at = COALESCE(stash_at, updated_at),
    updated_at = CURRENT_TIMESTAMP(3)
WHERE decision = 'UNDECIDED';

-- 2. 列定义：默认值改为 STASHED，注释同步收敛
ALTER TABLE jobs
  MODIFY COLUMN decision VARCHAR(12) NOT NULL DEFAULT 'STASHED'
  COMMENT 'STASHED / APPLIED / ABANDONED';
