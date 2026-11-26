-- 岗位方向分类规则表。
--
-- 原先 21 条分类规则是 CareerMarketService.classify 里的一长串 if-else，
-- 现在搬进本表：按 priority 升序匹配，命中第一条即停，priority 必须唯一标识一组关键词。
-- 应用侧读不到本表（或表为空）时，回退到 resources/data/direction-rules.json。
--
-- 加一个新方向：向本表插几行（同一个 priority 对应同一方向），再插一条 career_directions。
-- 故意不加 career_directions 外键：部分历史库里方向编码不全，加了会导致迁移失败。

CREATE TABLE IF NOT EXISTS `direction_rules` (
    `id` BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    `direction_code` VARCHAR(32) NOT NULL COMMENT '细分方向编码，如 BACKEND',
    `family_code` VARCHAR(32) NOT NULL COMMENT '所属大类编码，如 TECH',
    `keyword` VARCHAR(64) NOT NULL COMMENT '标题命中词',
    `priority` INT NOT NULL COMMENT '匹配优先级，小的先匹配；同一方向的多行共用同一个值',
    `enabled` TINYINT(1) NOT NULL DEFAULT 1,
    `created_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    `updated_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_direction_rule` (`direction_code`, `keyword`),
    KEY `idx_direction_rule_priority` (`enabled`, `priority`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

-- 初始数据：与原 if-else 一一对应，共 21 组 / 125 个关键词。
INSERT IGNORE INTO `direction_rules` (`direction_code`, `family_code`, `keyword`, `priority`) VALUES
    ('OPERATION', 'OPERATIONS', '产品运营', 10);
INSERT IGNORE INTO `direction_rules` (`direction_code`, `family_code`, `keyword`, `priority`) VALUES
    ('PRODUCT', 'PRODUCT_DESIGN', '产品经理', 20),
    ('PRODUCT', 'PRODUCT_DESIGN', '产品专员', 20),
    ('PRODUCT', 'PRODUCT_DESIGN', '产品助理', 20),
    ('PRODUCT', 'PRODUCT_DESIGN', '产品总监', 20),
    ('PRODUCT', 'PRODUCT_DESIGN', '产品负责人', 20),
    ('PRODUCT', 'PRODUCT_DESIGN', 'product manager', 20);
INSERT IGNORE INTO `direction_rules` (`direction_code`, `family_code`, `keyword`, `priority`) VALUES
    ('OPERATION', 'OPERATIONS', '运营', 30),
    ('OPERATION', 'OPERATIONS', '内容编辑', 30),
    ('OPERATION', 'OPERATIONS', '新媒体', 30),
    ('OPERATION', 'OPERATIONS', '用户增长', 30),
    ('OPERATION', 'OPERATIONS', '社群', 30);
INSERT IGNORE INTO `direction_rules` (`direction_code`, `family_code`, `keyword`, `priority`) VALUES
    ('DESIGN', 'PRODUCT_DESIGN', '设计师', 40),
    ('DESIGN', 'PRODUCT_DESIGN', 'ui', 40),
    ('DESIGN', 'PRODUCT_DESIGN', 'ux', 40),
    ('DESIGN', 'PRODUCT_DESIGN', '交互设计', 40),
    ('DESIGN', 'PRODUCT_DESIGN', '视觉设计', 40),
    ('DESIGN', 'PRODUCT_DESIGN', '平面设计', 40),
    ('DESIGN', 'PRODUCT_DESIGN', '工业设计', 40),
    ('DESIGN', 'PRODUCT_DESIGN', '用户研究', 40);
INSERT IGNORE INTO `direction_rules` (`direction_code`, `family_code`, `keyword`, `priority`) VALUES
    ('DATA_ANALYST', 'TECH', '数据分析', 50),
    ('DATA_ANALYST', 'TECH', '商业分析', 50),
    ('DATA_ANALYST', 'TECH', 'bi分析', 50),
    ('DATA_ANALYST', 'TECH', '数据运营', 50),
    ('DATA_ANALYST', 'TECH', '数据科学', 50),
    ('DATA_ANALYST', 'TECH', 'data analyst', 50);
INSERT IGNORE INTO `direction_rules` (`direction_code`, `family_code`, `keyword`, `priority`) VALUES
    ('DATA_ENGINEER', 'TECH', '数据开发', 60),
    ('DATA_ENGINEER', 'TECH', '数据仓库', 60),
    ('DATA_ENGINEER', 'TECH', '数仓', 60),
    ('DATA_ENGINEER', 'TECH', 'etl', 60),
    ('DATA_ENGINEER', 'TECH', '大数据开发', 60),
    ('DATA_ENGINEER', 'TECH', '数据平台', 60),
    ('DATA_ENGINEER', 'TECH', 'data engineer', 60);
INSERT IGNORE INTO `direction_rules` (`direction_code`, `family_code`, `keyword`, `priority`) VALUES
    ('FULLSTACK', 'TECH', '全栈', 70),
    ('FULLSTACK', 'TECH', 'full stack', 70),
    ('FULLSTACK', 'TECH', 'fullstack', 70);
INSERT IGNORE INTO `direction_rules` (`direction_code`, `family_code`, `keyword`, `priority`) VALUES
    ('FRONTEND', 'TECH', '前端', 80),
    ('FRONTEND', 'TECH', 'h5', 80),
    ('FRONTEND', 'TECH', '小程序', 80),
    ('FRONTEND', 'TECH', 'react', 80),
    ('FRONTEND', 'TECH', 'vue', 80),
    ('FRONTEND', 'TECH', 'web开发', 80);
INSERT IGNORE INTO `direction_rules` (`direction_code`, `family_code`, `keyword`, `priority`) VALUES
    ('TEST_DEV', 'TECH', '测试', 90),
    ('TEST_DEV', 'TECH', 'qa', 90),
    ('TEST_DEV', 'TECH', 'quality assurance', 90);
INSERT IGNORE INTO `direction_rules` (`direction_code`, `family_code`, `keyword`, `priority`) VALUES
    ('AI_APP', 'TECH', '算法', 100),
    ('AI_APP', 'TECH', '人工智能', 100),
    ('AI_APP', 'TECH', '大模型', 100),
    ('AI_APP', 'TECH', 'llm', 100),
    ('AI_APP', 'TECH', '机器学习', 100),
    ('AI_APP', 'TECH', '深度学习', 100),
    ('AI_APP', 'TECH', 'nlp', 100),
    ('AI_APP', 'TECH', '计算机视觉', 100),
    ('AI_APP', 'TECH', 'ai开发', 100),
    ('AI_APP', 'TECH', 'ai工程师', 100);
INSERT IGNORE INTO `direction_rules` (`direction_code`, `family_code`, `keyword`, `priority`) VALUES
    ('BACKEND', 'TECH', '后端', 110),
    ('BACKEND', 'TECH', 'java', 110),
    ('BACKEND', 'TECH', '服务端', 110),
    ('BACKEND', 'TECH', 'golang', 110),
    ('BACKEND', 'TECH', 'go开发', 110),
    ('BACKEND', 'TECH', 'python开发', 110),
    ('BACKEND', 'TECH', 'php', 110),
    ('BACKEND', 'TECH', 'c++', 110),
    ('BACKEND', 'TECH', 'c#', 110),
    ('BACKEND', 'TECH', '.net', 110),
    ('BACKEND', 'TECH', 'node.js', 110),
    ('BACKEND', 'TECH', 'nodejs', 110),
    ('BACKEND', 'TECH', '开发工程师', 110);
INSERT IGNORE INTO `direction_rules` (`direction_code`, `family_code`, `keyword`, `priority`) VALUES
    ('SALES', 'MARKETING_SALES', '销售', 120),
    ('SALES', 'MARKETING_SALES', '客户经理', 120),
    ('SALES', 'MARKETING_SALES', '商务拓展', 120),
    ('SALES', 'MARKETING_SALES', 'bd', 120),
    ('SALES', 'MARKETING_SALES', '大客户', 120),
    ('SALES', 'MARKETING_SALES', '渠道经理', 120);
INSERT IGNORE INTO `direction_rules` (`direction_code`, `family_code`, `keyword`, `priority`) VALUES
    ('MARKETING', 'MARKETING_SALES', '市场', 130),
    ('MARKETING', 'MARKETING_SALES', '品牌', 130),
    ('MARKETING', 'MARKETING_SALES', '营销', 130),
    ('MARKETING', 'MARKETING_SALES', '推广', 130),
    ('MARKETING', 'MARKETING_SALES', '投放', 130),
    ('MARKETING', 'MARKETING_SALES', '公关', 130);
INSERT IGNORE INTO `direction_rules` (`direction_code`, `family_code`, `keyword`, `priority`) VALUES
    ('HR', 'CORPORATE', '人力资源', 140),
    ('HR', 'CORPORATE', 'hr', 140),
    ('HR', 'CORPORATE', '招聘', 140),
    ('HR', 'CORPORATE', '员工关系', 140),
    ('HR', 'CORPORATE', '薪酬', 140),
    ('HR', 'CORPORATE', '绩效', 140);
INSERT IGNORE INTO `direction_rules` (`direction_code`, `family_code`, `keyword`, `priority`) VALUES
    ('LEGAL_ADMIN', 'CORPORATE', '行政', 150),
    ('LEGAL_ADMIN', 'CORPORATE', '法务', 150),
    ('LEGAL_ADMIN', 'CORPORATE', '合规', 150),
    ('LEGAL_ADMIN', 'CORPORATE', '秘书', 150),
    ('LEGAL_ADMIN', 'CORPORATE', '前台', 150);
INSERT IGNORE INTO `direction_rules` (`direction_code`, `family_code`, `keyword`, `priority`) VALUES
    ('RISK', 'FINANCE', '风控', 160),
    ('RISK', 'FINANCE', '风险', 160),
    ('RISK', 'FINANCE', '信用', 160);
INSERT IGNORE INTO `direction_rules` (`direction_code`, `family_code`, `keyword`, `priority`) VALUES
    ('FINANCE_ANALYSIS', 'FINANCE', '财务', 170),
    ('FINANCE_ANALYSIS', 'FINANCE', '会计', 170),
    ('FINANCE_ANALYSIS', 'FINANCE', '审计', 170),
    ('FINANCE_ANALYSIS', 'FINANCE', '税务', 170),
    ('FINANCE_ANALYSIS', 'FINANCE', '出纳', 170),
    ('FINANCE_ANALYSIS', 'FINANCE', '金融', 170),
    ('FINANCE_ANALYSIS', 'FINANCE', '投资', 170),
    ('FINANCE_ANALYSIS', 'FINANCE', '投研', 170),
    ('FINANCE_ANALYSIS', 'FINANCE', '证券', 170),
    ('FINANCE_ANALYSIS', 'FINANCE', '基金', 170),
    ('FINANCE_ANALYSIS', 'FINANCE', '银行', 170);
INSERT IGNORE INTO `direction_rules` (`direction_code`, `family_code`, `keyword`, `priority`) VALUES
    ('PROCUREMENT', 'SUPPLY_CHAIN', '采购', 180),
    ('PROCUREMENT', 'SUPPLY_CHAIN', '供应链', 180),
    ('PROCUREMENT', 'SUPPLY_CHAIN', '物流', 180),
    ('PROCUREMENT', 'SUPPLY_CHAIN', '仓储', 180);
INSERT IGNORE INTO `direction_rules` (`direction_code`, `family_code`, `keyword`, `priority`) VALUES
    ('QUALITY_MFG', 'SUPPLY_CHAIN', '生产', 190),
    ('QUALITY_MFG', 'SUPPLY_CHAIN', '制造', 190),
    ('QUALITY_MFG', 'SUPPLY_CHAIN', '质量', 190),
    ('QUALITY_MFG', 'SUPPLY_CHAIN', '工艺', 190),
    ('QUALITY_MFG', 'SUPPLY_CHAIN', '设备', 190),
    ('QUALITY_MFG', 'SUPPLY_CHAIN', '厂务', 190);
INSERT IGNORE INTO `direction_rules` (`direction_code`, `family_code`, `keyword`, `priority`) VALUES
    ('TEACHING', 'EDUCATION_HEALTH', '教师', 200),
    ('TEACHING', 'EDUCATION_HEALTH', '讲师', 200),
    ('TEACHING', 'EDUCATION_HEALTH', '教学', 200),
    ('TEACHING', 'EDUCATION_HEALTH', '课程', 200),
    ('TEACHING', 'EDUCATION_HEALTH', '教研', 200);
INSERT IGNORE INTO `direction_rules` (`direction_code`, `family_code`, `keyword`, `priority`) VALUES
    ('HEALTHCARE', 'EDUCATION_HEALTH', '医生', 210),
    ('HEALTHCARE', 'EDUCATION_HEALTH', '护士', 210),
    ('HEALTHCARE', 'EDUCATION_HEALTH', '临床', 210),
    ('HEALTHCARE', 'EDUCATION_HEALTH', '护理', 210),
    ('HEALTHCARE', 'EDUCATION_HEALTH', '健康管理', 210);
