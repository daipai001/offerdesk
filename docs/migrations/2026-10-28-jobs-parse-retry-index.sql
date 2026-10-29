-- 解析失败自动重试：调度按 parse_status + updated_at 扫描候选岗位，补索引避免全表扫描。
ALTER TABLE jobs ADD INDEX idx_jobs_parse_retry (parse_status, updated_at);
