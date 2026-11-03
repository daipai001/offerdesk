-- 公共岗位统计 OBSERVED 切换验收数据。
--
-- 目的：临时造 12 个同一岗位标题的去重岗位，验证：
--   标题簇 >=10 / 方向 >=10 / 职业大类 >=10 时是否切换真实统计。
--
-- 仅用于本地测试。执行后需要调用管理端 POST /admin/career/rebuild，
-- 或者由测试脚本自动调用。
--
-- 清理（重要，公共样本不会随用户删除而自动消失）：
--   DELETE FROM job_market_samples WHERE source_hash LIKE 'obs%';
--   DELETE FROM job_requirements WHERE user_id = 9104;
--   DELETE FROM jobs WHERE user_id = 9104;
--   DELETE FROM users WHERE id = 9104;
--   然后再调用一次 POST /admin/career/rebuild，删除空标题簇并恢复统计。

SET NAMES utf8mb4;

DELETE FROM job_market_samples WHERE source_hash LIKE 'obs%';
DELETE FROM job_requirements WHERE user_id = 9104;
DELETE FROM jobs WHERE user_id = 9104;
DELETE FROM users WHERE id = 9104;

INSERT INTO users (id, openid, nickname, city, status)
VALUES (9104, 'observed_eval_9104', '统计验收账号', '广州', 'ACTIVE');

INSERT INTO jobs (user_id, company, title, city, salary_range, jd_raw, dedupe_hash,
                  decision, stash_at, parse_status, parse_engine, job_family, version)
WITH RECURSIVE seq AS (
    SELECT 1 AS n
    UNION ALL
    SELECT n + 1 FROM seq WHERE n < 12
)
SELECT 9104,
       CONCAT('观测测试公司', n),
       'Java 后端开发工程师',
       '广州',
       '20-30K',
       CONCAT('观测测试 JD ', n, '：熟悉 Java、Spring Boot、MySQL、Redis，具备良好的沟通能力。'),
       CONCAT('obs', LPAD(n, 37, '0')),
       'STASHED', CURRENT_TIMESTAMP(3), 'PARSED', 'RULE', 'TECH', 1
FROM seq;

INSERT INTO job_requirements (user_id, job_id, content, req_type, weight, confidence, sort_no)
SELECT 9104, id, '熟悉 Java、Spring Boot、MySQL', 'SKILL', 3, 0.98, 1
FROM jobs WHERE user_id = 9104;

INSERT INTO job_requirements (user_id, job_id, content, req_type, weight, confidence, sort_no)
SELECT 9104, id, '熟悉 Redis、消息队列和分布式系统', 'SKILL', 3, 0.96, 2
FROM jobs WHERE user_id = 9104;

INSERT INTO job_requirements (user_id, job_id, content, req_type, weight, confidence, sort_no)
SELECT 9104, id, '具备良好的沟通能力和团队协作精神', 'OTHER', 3, 0.90, 3
FROM jobs WHERE user_id = 9104;

SELECT COUNT(*) AS jobs_created FROM jobs WHERE user_id = 9104;
SELECT COUNT(*) AS requirements_created FROM job_requirements WHERE user_id = 9104;
