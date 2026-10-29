-- 保留策略清理：按 created_at 删除过期审计日志与解析日志，补索引避免全表扫描。
ALTER TABLE audit_logs ADD INDEX idx_audit_created (created_at);
ALTER TABLE analyzer_logs ADD INDEX idx_analyzer_created (created_at);
