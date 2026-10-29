-- 记录简历导入实际使用的解析引擎，便于前端展示「外部 AI / 本地规则」。
ALTER TABLE resume_imports ADD COLUMN parse_engine VARCHAR(8) NULL AFTER parsed_snapshot;
