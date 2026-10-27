-- OfferDesk v1.11 数据库增量（在 schema-v1.10-profile.sql 之后执行）
-- 目标：MySQL 8.0.16+
-- 内容：报告 AI 解读表。AI 只保存解读与建议，不修改 match_reports 的分数和快照。
-- 如果已经执行过 docs/migrations/2026-10-25-ai-analysis.sql，请不要重复执行本文件。

SET NAMES utf8mb4;

CREATE TABLE IF NOT EXISTS ai_analyses (
  id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  user_id BIGINT UNSIGNED NOT NULL,
  report_id BIGINT UNSIGNED NOT NULL,
  kind VARCHAR(16) NOT NULL DEFAULT 'MATCH_REVIEW' COMMENT '分析类型，当前只有 MATCH_REVIEW',
  content JSON NOT NULL COMMENT '模型输出的 summary/strengths/risks/actions',
  model VARCHAR(64) NULL COMMENT '生成该结论的模型名',
  created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  PRIMARY KEY (id),
  UNIQUE KEY uk_report_kind (report_id, kind),
  KEY idx_user_time (user_id, created_at DESC),
  CONSTRAINT fk_ai_report_user FOREIGN KEY (report_id, user_id)
    REFERENCES match_reports (id, user_id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
