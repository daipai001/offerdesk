-- 版本槽位归档：每份简历最多 3 个可见版本，旧版本归档后不再出现在版本列表。
-- 历史报告仍通过 resume_versions.id 读取，不删除数据。
ALTER TABLE resume_versions ADD COLUMN archived_at DATETIME(3) NULL AFTER is_default;
ALTER TABLE resume_versions ADD KEY idx_resume_archived (resume_id, archived_at);
