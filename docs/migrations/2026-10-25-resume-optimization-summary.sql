-- OfferDesk v1.12 增量：岗位定制优化结论摘要
-- 目标：MySQL 8.0.16+
-- resume_optimizations 主表已存在于 schema-v1.8，这里只补 AI/规则生成的摘要字段。

SET NAMES utf8mb4;

ALTER TABLE resume_optimizations
  ADD COLUMN summary VARCHAR(512) NULL
    COMMENT '本次优化的结论摘要；没有可安全改写项时说明原因' AFTER suggestions;
