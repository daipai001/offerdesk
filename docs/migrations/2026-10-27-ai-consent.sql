-- 迁移时间：2026-10-27
-- 关联增量：docs/migrations/2026-10-27-multi-resume.sql
-- 内容：记录用户是否明确授权使用外部 AI 模型解析/分析。
-- 默认关闭，未授权时后端只使用本地规则，不调用外部模型。

SET NAMES utf8mb4;

ALTER TABLE users
  ADD COLUMN ai_consent TINYINT(1) NOT NULL DEFAULT 0
  COMMENT '是否授权外部 AI 模型处理数据'
  AFTER desensitize_before_parse;
