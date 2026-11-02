-- OfferDesk 演示/测试库种子数据（不参与自动迁移）
--
-- 用途：
--   1. 给测试账号补一份求职画像，避免匹配报告的“城市”硬门槛一直是 NEAR；
--   2. 给管理端“规则与词典”补一版已发布的基础规则，让规则页和技能别名归一化有数据。
--
-- 默认用户：58（当前演示账号）。换账号时改下面的 @user_id。
-- 可重复执行：已存在的画像不会覆盖，已存在的规则版本/规则行不会重复插入。
--
-- 执行：
--   Get-Content -Raw docs/migrations/manual/seed-demo-data.sql |
--     & 'C:\Program Files\MySQL\MySQL Server 8.4\bin\mysql.exe' --default-character-set=utf8mb4 offerdesk

SET NAMES utf8mb4;
SET @user_id := 58;
SET @admin_id := (SELECT id FROM admin_users ORDER BY id LIMIT 1);

-- 1. 测试账号画像：只补缺失行，不覆盖用户已填写的资料。
INSERT IGNORE INTO user_profiles
    (user_id, years_experience, highest_degree, target_cities, expected_salary, target_families, seniority)
VALUES
    (@user_id, 3.0, 'BACHELOR', JSON_ARRAY('广州'), NULL, JSON_ARRAY('技术'), 'MID');

-- 已有画像但字段为空时只补空值，不覆盖用户已经填写的资料。
UPDATE user_profiles
SET years_experience = COALESCE(years_experience, 3.0),
    highest_degree = COALESCE(highest_degree, 'BACHELOR'),
    target_cities = COALESCE(target_cities, JSON_ARRAY('广州')),
    target_families = COALESCE(target_families, JSON_ARRAY('技术')),
    seniority = COALESCE(seniority, 'MID')
WHERE user_id = @user_id;

-- 2. 岗位族基础规则（v1，已发布）
INSERT INTO rule_versions
    (rule_type, version, version_no, status, rule_count, note, snapshot, diff,
     created_by_admin_id, published_by_admin_id, published_at)
SELECT 'JOB_FAMILY', 'v1', 1, 'PUBLISHED', 7, '演示基础岗位族规则',
       CAST('{"schema_version":2,"rules":[
         {"family":"TECH","parent":null,"keywords":["技术","研发","开发","后端","前端","全栈","测试","运维","架构","android","ios","小程序"],"enabled":true},
         {"family":"DATA","parent":null,"keywords":["数据","数据分析","数据开发","算法","机器学习","ai"],"enabled":true},
         {"family":"PRODUCT","parent":null,"keywords":["产品","产品经理"],"enabled":true},
         {"family":"DESIGN","parent":null,"keywords":["设计","ui","ux","交互","视觉"],"enabled":true},
         {"family":"OPERATION","parent":null,"keywords":["运营","用户运营","内容运营"],"enabled":true},
         {"family":"SALES","parent":null,"keywords":["销售","市场","商务","客户"],"enabled":true},
         {"family":"OTHER","parent":null,"keywords":["其他"],"enabled":true}
       ]}' AS JSON),
       NULL, @admin_id, @admin_id, CURRENT_TIMESTAMP(3)
FROM DUAL
WHERE NOT EXISTS (
    SELECT 1 FROM rule_versions
    WHERE rule_type = 'JOB_FAMILY' AND status = 'PUBLISHED'
);

SET @jf_id := (
    SELECT id FROM rule_versions
    WHERE rule_type = 'JOB_FAMILY' AND version = 'v1' AND status = 'PUBLISHED'
    LIMIT 1
);

INSERT INTO job_family_rules
    (family, parent_family, keywords, version, version_no, rule_version_id, enabled)
SELECT 'TECH', NULL,
       JSON_ARRAY('技术','研发','开发','后端','前端','全栈','测试','运维','架构','android','ios','小程序'),
       'v1', 1, @jf_id, 1
FROM DUAL
WHERE @jf_id IS NOT NULL AND NOT EXISTS (
    SELECT 1 FROM job_family_rules WHERE rule_version_id = @jf_id AND family = 'TECH'
);

INSERT INTO job_family_rules
    (family, parent_family, keywords, version, version_no, rule_version_id, enabled)
SELECT 'DATA', NULL,
       JSON_ARRAY('数据','数据分析','数据开发','算法','机器学习','ai'),
       'v1', 1, @jf_id, 1
FROM DUAL
WHERE @jf_id IS NOT NULL AND NOT EXISTS (
    SELECT 1 FROM job_family_rules WHERE rule_version_id = @jf_id AND family = 'DATA'
);

INSERT INTO job_family_rules
    (family, parent_family, keywords, version, version_no, rule_version_id, enabled)
SELECT 'PRODUCT', NULL,
       JSON_ARRAY('产品','产品经理'),
       'v1', 1, @jf_id, 1
FROM DUAL
WHERE @jf_id IS NOT NULL AND NOT EXISTS (
    SELECT 1 FROM job_family_rules WHERE rule_version_id = @jf_id AND family = 'PRODUCT'
);

INSERT INTO job_family_rules
    (family, parent_family, keywords, version, version_no, rule_version_id, enabled)
SELECT 'DESIGN', NULL,
       JSON_ARRAY('设计','ui','ux','交互','视觉'),
       'v1', 1, @jf_id, 1
FROM DUAL
WHERE @jf_id IS NOT NULL AND NOT EXISTS (
    SELECT 1 FROM job_family_rules WHERE rule_version_id = @jf_id AND family = 'DESIGN'
);

INSERT INTO job_family_rules
    (family, parent_family, keywords, version, version_no, rule_version_id, enabled)
SELECT 'OPERATION', NULL,
       JSON_ARRAY('运营','用户运营','内容运营'),
       'v1', 1, @jf_id, 1
FROM DUAL
WHERE @jf_id IS NOT NULL AND NOT EXISTS (
    SELECT 1 FROM job_family_rules WHERE rule_version_id = @jf_id AND family = 'OPERATION'
);

INSERT INTO job_family_rules
    (family, parent_family, keywords, version, version_no, rule_version_id, enabled)
SELECT 'SALES', NULL,
       JSON_ARRAY('销售','市场','商务','客户'),
       'v1', 1, @jf_id, 1
FROM DUAL
WHERE @jf_id IS NOT NULL AND NOT EXISTS (
    SELECT 1 FROM job_family_rules WHERE rule_version_id = @jf_id AND family = 'SALES'
);

INSERT INTO job_family_rules
    (family, parent_family, keywords, version, version_no, rule_version_id, enabled)
SELECT 'OTHER', NULL,
       JSON_ARRAY('其他'),
       'v1', 1, @jf_id, 1
FROM DUAL
WHERE @jf_id IS NOT NULL AND NOT EXISTS (
    SELECT 1 FROM job_family_rules WHERE rule_version_id = @jf_id AND family = 'OTHER'
);

-- 3. 技能别名基础规则（v1，已发布）
INSERT INTO rule_versions
    (rule_type, version, version_no, status, rule_count, note, snapshot, diff,
     created_by_admin_id, published_by_admin_id, published_at)
SELECT 'SKILL_ALIAS', 'v1', 1, 'PUBLISHED', 13, '演示基础技能别名规则',
       CAST('{"schema_version":2,"rules":[
         {"alias":"js","canonical":"JavaScript","enabled":true},
         {"alias":"javascript","canonical":"JavaScript","enabled":true},
         {"alias":"ts","canonical":"TypeScript","enabled":true},
         {"alias":"typescript","canonical":"TypeScript","enabled":true},
         {"alias":"vue","canonical":"Vue","enabled":true},
         {"alias":"vue.js","canonical":"Vue","enabled":true},
         {"alias":"vue3","canonical":"Vue","enabled":true},
         {"alias":"react","canonical":"React","enabled":true},
         {"alias":"springboot","canonical":"Spring Boot","enabled":true},
         {"alias":"spring boot","canonical":"Spring Boot","enabled":true},
         {"alias":"mysql","canonical":"MySQL","enabled":true},
         {"alias":"redis","canonical":"Redis","enabled":true},
         {"alias":"k8s","canonical":"Kubernetes","enabled":true}
       ]}' AS JSON),
       NULL, @admin_id, @admin_id, CURRENT_TIMESTAMP(3)
FROM DUAL
WHERE NOT EXISTS (
    SELECT 1 FROM rule_versions
    WHERE rule_type = 'SKILL_ALIAS' AND status = 'PUBLISHED'
);

SET @sa_id := (
    SELECT id FROM rule_versions
    WHERE rule_type = 'SKILL_ALIAS' AND version = 'v1' AND status = 'PUBLISHED'
    LIMIT 1
);

INSERT INTO skill_alias_rules
    (canonical_skill, alias, normalized_alias, version, version_no, rule_version_id, enabled)
SELECT 'JavaScript', 'js', 'js', 'v1', 1, @sa_id, 1
FROM DUAL
WHERE @sa_id IS NOT NULL AND NOT EXISTS (
    SELECT 1 FROM skill_alias_rules WHERE rule_version_id = @sa_id AND normalized_alias = 'js'
);

INSERT INTO skill_alias_rules
    (canonical_skill, alias, normalized_alias, version, version_no, rule_version_id, enabled)
SELECT 'JavaScript', 'javascript', 'javascript', 'v1', 1, @sa_id, 1
FROM DUAL
WHERE @sa_id IS NOT NULL AND NOT EXISTS (
    SELECT 1 FROM skill_alias_rules WHERE rule_version_id = @sa_id AND normalized_alias = 'javascript'
);

INSERT INTO skill_alias_rules
    (canonical_skill, alias, normalized_alias, version, version_no, rule_version_id, enabled)
SELECT 'TypeScript', 'ts', 'ts', 'v1', 1, @sa_id, 1
FROM DUAL
WHERE @sa_id IS NOT NULL AND NOT EXISTS (
    SELECT 1 FROM skill_alias_rules WHERE rule_version_id = @sa_id AND normalized_alias = 'ts'
);

INSERT INTO skill_alias_rules
    (canonical_skill, alias, normalized_alias, version, version_no, rule_version_id, enabled)
SELECT 'TypeScript', 'typescript', 'typescript', 'v1', 1, @sa_id, 1
FROM DUAL
WHERE @sa_id IS NOT NULL AND NOT EXISTS (
    SELECT 1 FROM skill_alias_rules WHERE rule_version_id = @sa_id AND normalized_alias = 'typescript'
);

INSERT INTO skill_alias_rules
    (canonical_skill, alias, normalized_alias, version, version_no, rule_version_id, enabled)
SELECT 'Vue', 'vue', 'vue', 'v1', 1, @sa_id, 1
FROM DUAL
WHERE @sa_id IS NOT NULL AND NOT EXISTS (
    SELECT 1 FROM skill_alias_rules WHERE rule_version_id = @sa_id AND normalized_alias = 'vue'
);

INSERT INTO skill_alias_rules
    (canonical_skill, alias, normalized_alias, version, version_no, rule_version_id, enabled)
SELECT 'Vue', 'vue.js', 'vue.js', 'v1', 1, @sa_id, 1
FROM DUAL
WHERE @sa_id IS NOT NULL AND NOT EXISTS (
    SELECT 1 FROM skill_alias_rules WHERE rule_version_id = @sa_id AND normalized_alias = 'vue.js'
);

INSERT INTO skill_alias_rules
    (canonical_skill, alias, normalized_alias, version, version_no, rule_version_id, enabled)
SELECT 'Vue', 'vue3', 'vue3', 'v1', 1, @sa_id, 1
FROM DUAL
WHERE @sa_id IS NOT NULL AND NOT EXISTS (
    SELECT 1 FROM skill_alias_rules WHERE rule_version_id = @sa_id AND normalized_alias = 'vue3'
);

INSERT INTO skill_alias_rules
    (canonical_skill, alias, normalized_alias, version, version_no, rule_version_id, enabled)
SELECT 'React', 'react', 'react', 'v1', 1, @sa_id, 1
FROM DUAL
WHERE @sa_id IS NOT NULL AND NOT EXISTS (
    SELECT 1 FROM skill_alias_rules WHERE rule_version_id = @sa_id AND normalized_alias = 'react'
);

INSERT INTO skill_alias_rules
    (canonical_skill, alias, normalized_alias, version, version_no, rule_version_id, enabled)
SELECT 'Spring Boot', 'springboot', 'springboot', 'v1', 1, @sa_id, 1
FROM DUAL
WHERE @sa_id IS NOT NULL AND NOT EXISTS (
    SELECT 1 FROM skill_alias_rules WHERE rule_version_id = @sa_id AND normalized_alias = 'springboot'
);

INSERT INTO skill_alias_rules
    (canonical_skill, alias, normalized_alias, version, version_no, rule_version_id, enabled)
SELECT 'Spring Boot', 'spring boot', 'spring boot', 'v1', 1, @sa_id, 1
FROM DUAL
WHERE @sa_id IS NOT NULL AND NOT EXISTS (
    SELECT 1 FROM skill_alias_rules WHERE rule_version_id = @sa_id AND normalized_alias = 'spring boot'
);

INSERT INTO skill_alias_rules
    (canonical_skill, alias, normalized_alias, version, version_no, rule_version_id, enabled)
SELECT 'MySQL', 'mysql', 'mysql', 'v1', 1, @sa_id, 1
FROM DUAL
WHERE @sa_id IS NOT NULL AND NOT EXISTS (
    SELECT 1 FROM skill_alias_rules WHERE rule_version_id = @sa_id AND normalized_alias = 'mysql'
);

INSERT INTO skill_alias_rules
    (canonical_skill, alias, normalized_alias, version, version_no, rule_version_id, enabled)
SELECT 'Redis', 'redis', 'redis', 'v1', 1, @sa_id, 1
FROM DUAL
WHERE @sa_id IS NOT NULL AND NOT EXISTS (
    SELECT 1 FROM skill_alias_rules WHERE rule_version_id = @sa_id AND normalized_alias = 'redis'
);

INSERT INTO skill_alias_rules
    (canonical_skill, alias, normalized_alias, version, version_no, rule_version_id, enabled)
SELECT 'Kubernetes', 'k8s', 'k8s', 'v1', 1, @sa_id, 1
FROM DUAL
WHERE @sa_id IS NOT NULL AND NOT EXISTS (
    SELECT 1 FROM skill_alias_rules WHERE rule_version_id = @sa_id AND normalized_alias = 'k8s'
);

SELECT @user_id AS seeded_user_id,
       (SELECT COUNT(*) FROM user_profiles WHERE user_id = @user_id) AS profile_rows,
       @jf_id AS job_family_rule_version_id,
       (SELECT COUNT(*) FROM job_family_rules WHERE rule_version_id = @jf_id) AS job_family_rows,
       @sa_id AS skill_alias_rule_version_id,
       (SELECT COUNT(*) FROM skill_alias_rules WHERE rule_version_id = @sa_id) AS skill_alias_rows;
