-- 跨行业岗位能力抽取验收数据（8 个岗位）。
--
-- 目的：把人工核对语料从 12 个补到 20 个，并覆盖市场、人力、财务、采购、
-- 质量、教育、医疗、风控等非技术岗位。
--
-- 仅用于本地测试。清理：
--   DELETE FROM job_market_samples WHERE source_hash LIKE 'xind%';
--   DELETE FROM job_capability_extractions WHERE user_id = 9104;
--   DELETE FROM job_requirements WHERE user_id = 9104;
--   DELETE FROM jobs WHERE user_id = 9104;
--   DELETE FROM users WHERE id = 9104;
--   然后 POST /admin/career/rebuild 恢复公共统计。

SET NAMES utf8mb4;

DELETE FROM job_market_samples WHERE source_hash LIKE 'xind%';
DELETE FROM job_capability_extractions WHERE user_id = 9104;
DELETE FROM job_requirements WHERE user_id = 9104;
DELETE FROM jobs WHERE user_id = 9104;
DELETE FROM users WHERE id = 9104;

INSERT INTO users (id, openid, nickname, city, status)
VALUES (9104, 'cross_industry_eval_9104', '跨行业验收账号', '广州', 'ACTIVE');

INSERT INTO jobs (user_id, company, title, city, salary_range, jd_raw, dedupe_hash,
                  decision, stash_at, parse_status, parse_engine, job_family, version)
VALUES
(9104, '岭南品牌营销有限公司', '市场专员', '广州', '8-12K',
 '市场专员 JD：负责市场推广、品牌活动和投放执行；具备数据分析能力；良好的沟通协作能力。',
 CONCAT('xind', LPAD(1, 36, '0')), 'STASHED', CURRENT_TIMESTAMP(3), 'PARSED', 'RULE', 'SALES', 1),
(9104, '南方人才服务有限公司', '人力资源专员', '广州', '7-10K',
 '人力资源专员 JD：负责招聘、面试安排和员工关系维护；熟悉薪酬绩效和劳动法合规。',
 CONCAT('xind', LPAD(2, 36, '0')), 'STASHED', CURRENT_TIMESTAMP(3), 'PARSED', 'RULE', 'OTHER', 1),
(9104, '珠江实业集团', '财务分析师', '广州', '12-18K',
 '财务分析师 JD：负责财务分析、预算管理和经营分析；熟练使用 Excel 和财务系统；良好的沟通能力。',
 CONCAT('xind', LPAD(3, 36, '0')), 'STASHED', CURRENT_TIMESTAMP(3), 'PARSED', 'RULE', 'OTHER', 1),
(9104, '粤采供应链有限公司', '采购专员', '深圳', '9-13K',
 '采购专员 JD：负责采购、供应商管理和商务谈判；熟练使用 Excel 和 ERP 系统。',
 CONCAT('xind', LPAD(4, 36, '0')), 'STASHED', CURRENT_TIMESTAMP(3), 'PARSED', 'RULE', 'OTHER', 1),
(9104, '智造精密科技有限公司', '质量工程师', '东莞', '10-15K',
 '质量工程师 JD：负责质量管理、质量控制和 QC 流程；熟悉生产制造和工艺改进。',
 CONCAT('xind', LPAD(5, 36, '0')), 'STASHED', CURRENT_TIMESTAMP(3), 'PARSED', 'RULE', 'OTHER', 1),
(9104, '天河区实验小学', '小学数学教师', '广州', '8-12K',
 '小学数学教师 JD：负责小学数学教学和课程设计；良好的沟通能力和家长沟通能力。',
 CONCAT('xind', LPAD(6, 36, '0')), 'STASHED', CURRENT_TIMESTAMP(3), 'PARSED', 'RULE', 'OTHER', 1),
(9104, '广州市第一人民医院', '护士', '广州', '7-11K',
 '护士 JD：负责临床护理和患者健康管理；良好的沟通能力。',
 CONCAT('xind', LPAD(7, 36, '0')), 'STASHED', CURRENT_TIMESTAMP(3), 'PARSED', 'RULE', 'OTHER', 1),
(9104, '广发金融服务有限公司', '风控专员', '广州', '11-16K',
 '风控专员 JD：负责风险控制、信用审核和金融分析；熟练使用 Excel 和 SQL。',
 CONCAT('xind', LPAD(8, 36, '0')), 'STASHED', CURRENT_TIMESTAMP(3), 'PARSED', 'RULE', 'OTHER', 1);

INSERT INTO job_requirements (user_id, job_id, content, req_type, weight, confidence, sort_no)
SELECT 9104, id, '负责市场推广、品牌活动和投放执行', 'OTHER', 3, 0.95, 1 FROM jobs WHERE user_id = 9104 AND title = '市场专员';
INSERT INTO job_requirements (user_id, job_id, content, req_type, weight, confidence, sort_no)
SELECT 9104, id, '具备数据分析能力', 'SKILL', 3, 0.95, 2 FROM jobs WHERE user_id = 9104 AND title = '市场专员';
INSERT INTO job_requirements (user_id, job_id, content, req_type, weight, confidence, sort_no)
SELECT 9104, id, '良好的沟通协作能力', 'OTHER', 3, 0.90, 3 FROM jobs WHERE user_id = 9104 AND title = '市场专员';

INSERT INTO job_requirements (user_id, job_id, content, req_type, weight, confidence, sort_no)
SELECT 9104, id, '负责招聘、面试安排和员工关系维护', 'OTHER', 3, 0.95, 1 FROM jobs WHERE user_id = 9104 AND title = '人力资源专员';
INSERT INTO job_requirements (user_id, job_id, content, req_type, weight, confidence, sort_no)
SELECT 9104, id, '熟悉薪酬绩效和劳动法合规', 'SKILL', 3, 0.95, 2 FROM jobs WHERE user_id = 9104 AND title = '人力资源专员';

INSERT INTO job_requirements (user_id, job_id, content, req_type, weight, confidence, sort_no)
SELECT 9104, id, '负责财务分析、预算管理和经营分析', 'OTHER', 3, 0.95, 1 FROM jobs WHERE user_id = 9104 AND title = '财务分析师';
INSERT INTO job_requirements (user_id, job_id, content, req_type, weight, confidence, sort_no)
SELECT 9104, id, '熟练使用 Excel 和财务系统', 'SKILL', 3, 0.95, 2 FROM jobs WHERE user_id = 9104 AND title = '财务分析师';
INSERT INTO job_requirements (user_id, job_id, content, req_type, weight, confidence, sort_no)
SELECT 9104, id, '良好的沟通能力', 'OTHER', 3, 0.90, 3 FROM jobs WHERE user_id = 9104 AND title = '财务分析师';

INSERT INTO job_requirements (user_id, job_id, content, req_type, weight, confidence, sort_no)
SELECT 9104, id, '负责采购、供应商管理和商务谈判', 'OTHER', 3, 0.95, 1 FROM jobs WHERE user_id = 9104 AND title = '采购专员';
INSERT INTO job_requirements (user_id, job_id, content, req_type, weight, confidence, sort_no)
SELECT 9104, id, '熟练使用 Excel 和 ERP 系统', 'SKILL', 3, 0.95, 2 FROM jobs WHERE user_id = 9104 AND title = '采购专员';

INSERT INTO job_requirements (user_id, job_id, content, req_type, weight, confidence, sort_no)
SELECT 9104, id, '负责质量管理、质量控制和 QC 流程', 'OTHER', 3, 0.95, 1 FROM jobs WHERE user_id = 9104 AND title = '质量工程师';
INSERT INTO job_requirements (user_id, job_id, content, req_type, weight, confidence, sort_no)
SELECT 9104, id, '熟悉生产制造和工艺改进', 'SKILL', 3, 0.95, 2 FROM jobs WHERE user_id = 9104 AND title = '质量工程师';

INSERT INTO job_requirements (user_id, job_id, content, req_type, weight, confidence, sort_no)
SELECT 9104, id, '负责小学数学教学和课程设计', 'OTHER', 3, 0.95, 1 FROM jobs WHERE user_id = 9104 AND title = '小学数学教师';
INSERT INTO job_requirements (user_id, job_id, content, req_type, weight, confidence, sort_no)
SELECT 9104, id, '良好的沟通能力和家长沟通能力', 'OTHER', 3, 0.90, 2 FROM jobs WHERE user_id = 9104 AND title = '小学数学教师';

INSERT INTO job_requirements (user_id, job_id, content, req_type, weight, confidence, sort_no)
SELECT 9104, id, '负责临床护理和患者健康管理', 'OTHER', 3, 0.95, 1 FROM jobs WHERE user_id = 9104 AND title = '护士';
INSERT INTO job_requirements (user_id, job_id, content, req_type, weight, confidence, sort_no)
SELECT 9104, id, '良好的沟通能力', 'OTHER', 3, 0.90, 2 FROM jobs WHERE user_id = 9104 AND title = '护士';

INSERT INTO job_requirements (user_id, job_id, content, req_type, weight, confidence, sort_no)
SELECT 9104, id, '负责风险控制、信用审核和金融分析', 'OTHER', 3, 0.95, 1 FROM jobs WHERE user_id = 9104 AND title = '风控专员';
INSERT INTO job_requirements (user_id, job_id, content, req_type, weight, confidence, sort_no)
SELECT 9104, id, '熟练使用 Excel 和 SQL', 'SKILL', 3, 0.95, 2 FROM jobs WHERE user_id = 9104 AND title = '风控专员';

SELECT COUNT(*) AS jobs_created FROM jobs WHERE user_id = 9104;
SELECT COUNT(*) AS requirements_created FROM job_requirements WHERE user_id = 9104;
