-- OfferDesk 孤儿数据检查（物理外键移除后的补偿巡检）
-- 用法：
--   mysql -uroot -p --database=offerdesk --table < docs/sql/check-orphans.sql
-- 目标：所有查询应返回 0 行。建议发布后、数据修复后各执行一次。

-- 1. 投递缺失用户/岗位
SELECT 'applications_missing_user' AS check_name, a.id
FROM applications a
LEFT JOIN users u ON u.id = a.user_id
WHERE u.id IS NULL;

SELECT 'applications_missing_job' AS check_name, a.id
FROM applications a
LEFT JOIN jobs j ON j.id = a.job_id AND j.user_id = a.user_id
WHERE j.id IS NULL;

-- 2. 事件缺失投递/用户
SELECT 'application_events_missing_application' AS check_name, e.id
FROM application_events e
LEFT JOIN applications a ON a.id = e.application_id AND a.user_id = e.user_id
WHERE a.id IS NULL;

SELECT 'application_events_missing_user' AS check_name, e.id
FROM application_events e
LEFT JOIN users u ON u.id = e.user_id
WHERE u.id IS NULL;

-- 3. 简历版本/条目缺失简历/用户
SELECT 'resume_versions_missing_resume' AS check_name, rv.id
FROM resume_versions rv
LEFT JOIN resumes r ON r.id = rv.resume_id AND r.user_id = rv.user_id
WHERE r.id IS NULL;

SELECT 'resume_items_missing_resume' AS check_name, ri.id
FROM resume_items ri
LEFT JOIN resumes r ON r.id = ri.resume_id AND r.user_id = ri.user_id
WHERE r.id IS NULL;

-- 4. 匹配报告缺失岗位/用户/简历版本
SELECT 'match_reports_missing_job' AS check_name, mr.id
FROM match_reports mr
LEFT JOIN jobs j ON j.id = mr.job_id AND j.user_id = mr.user_id
WHERE j.id IS NULL;

SELECT 'match_reports_missing_resume_version' AS check_name, mr.id
FROM match_reports mr
LEFT JOIN resume_versions rv ON rv.id = mr.resume_version_id AND rv.user_id = mr.user_id
WHERE rv.id IS NULL;

-- 5. AI 分析缺失报告/用户
SELECT 'ai_analyses_missing_report' AS check_name, aa.id
FROM ai_analyses aa
LEFT JOIN match_reports mr ON mr.id = aa.report_id AND mr.user_id = aa.user_id
WHERE mr.id IS NULL;

-- 6. 面试/复盘缺失投递
SELECT 'interviews_missing_application' AS check_name, i.id
FROM interviews i
LEFT JOIN applications a ON a.id = i.application_id AND a.user_id = i.user_id
WHERE a.id IS NULL;

SELECT 'reviews_missing_application' AS check_name, rv.id
FROM reviews rv
LEFT JOIN applications a ON a.id = rv.application_id AND a.user_id = rv.user_id
WHERE a.id IS NULL;

-- 7. 任务缺失用户/岗位/投递
SELECT 'follow_up_tasks_missing_user' AS check_name, t.id
FROM follow_up_tasks t
LEFT JOIN users u ON u.id = t.user_id
WHERE u.id IS NULL;

SELECT 'follow_up_tasks_missing_job' AS check_name, t.id
FROM follow_up_tasks t
LEFT JOIN jobs j ON j.id = t.job_id AND j.user_id = t.user_id
WHERE j.id IS NULL;

-- 8. 用户画像与职业能力数据缺失用户
SELECT 'user_profiles_missing_user' AS check_name, p.user_id
FROM user_profiles p
LEFT JOIN users u ON u.id = p.user_id
WHERE u.id IS NULL;

SELECT 'career_events_missing_user' AS check_name, e.id
FROM career_events e
LEFT JOIN users u ON u.id = e.user_id
WHERE u.id IS NULL;

SELECT 'career_direction_feedback_missing_user' AS check_name, f.id
FROM career_direction_feedback f
LEFT JOIN users u ON u.id = f.user_id
WHERE u.id IS NULL;

SELECT 'user_capability_snapshots_missing_user' AS check_name, s.user_id
FROM user_capability_snapshots s
LEFT JOIN users u ON u.id = s.user_id
WHERE u.id IS NULL;

SELECT 'user_capability_evidence_missing_user' AS check_name, e.id
FROM user_capability_evidence e
LEFT JOIN users u ON u.id = e.user_id
WHERE u.id IS NULL;

SELECT 'user_capability_overrides_missing_user' AS check_name, o.id
FROM user_capability_overrides o
LEFT JOIN users u ON u.id = o.user_id
WHERE u.id IS NULL;

-- 9. AI 分析缺失用户（报告检查见第 5 节）
SELECT 'ai_analyses_missing_user' AS check_name, aa.id
FROM ai_analyses aa
LEFT JOIN users u ON u.id = aa.user_id
WHERE u.id IS NULL;

-- 10. 岗位能力抽取缺失用户/岗位/要求项
SELECT 'job_capability_extractions_missing_user' AS check_name, e.id
FROM job_capability_extractions e
LEFT JOIN users u ON u.id = e.user_id
WHERE u.id IS NULL;

SELECT 'job_capability_extractions_missing_job' AS check_name, e.id
FROM job_capability_extractions e
LEFT JOIN jobs j ON j.id = e.job_id AND j.user_id = e.user_id
WHERE j.id IS NULL;

SELECT 'job_capability_extractions_missing_requirement' AS check_name, e.id
FROM job_capability_extractions e
LEFT JOIN job_requirements r ON r.id = e.requirement_id AND r.user_id = e.user_id
WHERE e.requirement_id IS NOT NULL AND r.id IS NULL;

-- 说明：exports / deletion_requests 在用户物理删除后会保留脱敏工单（user_id 指向已删除用户），
-- 这是审计/交付要求，不作为孤儿数据。
