-- 匹配引擎升级到能力字典版本后，engine_version 需要容纳 match-capability-v2
ALTER TABLE match_reports
  MODIFY COLUMN engine_version VARCHAR(32) NOT NULL COMMENT '匹配引擎版本，用于报告回溯';
