-- OfferDesk v1.12 数据库增量（在 schema-v1.11-ai.sql 之后执行）
-- 目标：MySQL 8.0.16+
-- 内容：岗位定制优化结论摘要。resume_optimizations 主表在 schema-v1.8 已创建。
-- 如果已经执行过 docs/migrations/2026-10-25-resume-optimization-summary.sql，请不要重复执行本文件。

SET NAMES utf8mb4;

ALTER TABLE resume_optimizations
  ADD COLUMN summary VARCHAR(512) NULL
    COMMENT '本次优化的结论摘要；没有可安全改写项时说明原因' AFTER suggestions;
