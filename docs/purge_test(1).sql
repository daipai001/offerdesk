-- 注销验证：冷静期校验、导出/删除工单保留、审计匿名化
-- 前置：schema v1.9 admin 迁移已执行，purge_user 会同时校验 users.purge_at 与 deletion_requests.purge_at

USE offerdesk;

DELETE FROM exports WHERE error_type = 'PURGE_TEST';
DELETE FROM deletion_requests WHERE reason = 'PURGE_TEST';
DELETE FROM users WHERE openid = 'purge_test';

INSERT INTO users (openid, nickname, purge_at)
VALUES ('purge_test', 'P', DATE_SUB(CURRENT_TIMESTAMP(3), INTERVAL 1 DAY));
SET @U = LAST_INSERT_ID();

INSERT INTO jobs (user_id, company, title, jd_raw) VALUES (@U, '测试公司', '后端', 'JD');
SET @J = LAST_INSERT_ID();

-- 多简历：注销时必须能连同 resumes 及其条目、版本一起物理删除（外键不能阻塞）
INSERT INTO resumes (user_id, name, is_current) VALUES (@U, '自测简历', 1);
SET @R = LAST_INSERT_ID();
INSERT INTO resume_items (user_id, resume_id, category, title, content, version)
VALUES (@U, @R, 'PROJECT', '自测项目', '自测内容', 1);
INSERT INTO resume_versions (user_id, resume_id, name, item_snapshot, is_default)
VALUES (@U, @R, 'v1', '[]', 1);

INSERT INTO exports (user_id, scope, format, status, file_key, error_type)
VALUES (@U, 'ALL', 'CSV', 'DONE', 'test/export.csv', 'PURGE_TEST');

INSERT INTO deletion_requests (user_id, status, reason, created_at, purge_at)
VALUES (@U, 'COOLING', 'PURGE_TEST',
        DATE_SUB(CURRENT_TIMESTAMP(3), INTERVAL 8 DAY),
        DATE_SUB(CURRENT_TIMESTAMP(3), INTERVAL 1 DAY));

INSERT INTO audit_logs (user_id, actor_type, action, resource_type, resource_id)
VALUES (@U, 'USER', 'EXPORT', 'EXPORT', NULL),
       (@U, 'USER', 'DELETE', 'APPLICATION', NULL);

INSERT INTO analyzer_logs (user_id, target_type, target_id, mode)
VALUES (@U, 'JOB', @J, 'LLM'), (@U, 'JOB', @J, 'LLM');

SELECT 'purge 前' AS phase,
       (SELECT COUNT(*) FROM audit_logs WHERE user_id = @U) AS audits,
       (SELECT COUNT(*) FROM analyzer_logs WHERE user_id = @U) AS analyzers;

CALL purge_user(@U);

SELECT 'purge 后' AS phase,
       (SELECT COUNT(*) FROM users WHERE id = @U) AS users_left,
       (SELECT COUNT(*) FROM jobs WHERE user_id = @U) AS jobs_left,
       (SELECT COUNT(*) FROM resumes WHERE user_id = @U) AS resumes_left,
       (SELECT COUNT(*) FROM resume_items WHERE user_id = @U) AS items_left,
       (SELECT COUNT(*) FROM resume_versions WHERE user_id = @U) AS versions_left,
       (SELECT COUNT(*) FROM audit_logs WHERE user_id = @U) AS audits_left,
       (SELECT COUNT(*) FROM audit_logs WHERE user_id = 0) AS audits_anonymized,
       (SELECT COUNT(*) FROM analyzer_logs WHERE user_id = @U) AS analyzers_left,
       (SELECT COUNT(*) FROM exports WHERE error_type = 'PURGE_TEST' AND user_id IS NULL) AS exports_retained,
       (SELECT COUNT(*) FROM deletion_requests WHERE reason = 'PURGE_TEST' AND status = 'PURGED' AND user_id IS NULL) AS deletions_retained;

DELETE FROM exports WHERE error_type = 'PURGE_TEST';
DELETE FROM deletion_requests WHERE reason = 'PURGE_TEST';
