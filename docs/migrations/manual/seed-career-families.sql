-- 职业方向模块跨行业大类与冷启动基线（手动维护）
--
-- 目的：解决“只有计算机方向”的覆盖问题。职业大类是兜底层：
--   岗位标题簇样本 >= 10 -> 方向样本 >= 10 -> 职业大类样本 >= 10
--   -> 职业大类人工基线 -> 本次岗位 AI 参考标签
--
-- 执行：
--   $mysql = 'C:\Program Files\MySQL\MySQL Server 8.4\bin\mysql.exe'
--   cmd /c "`"$mysql`" --user=root --password=<密码> --database=offerdesk --default-character-set=utf8mb4 < `"docs/migrations/manual/seed-career-families.sql`""

SET NAMES utf8mb4;

-- 1. 职业大类
SET @families = '[
  {"code":"TECH","name":"技术研发","parent":null,"description":"研发、测试、数据与基础设施","sort":1,"enabled":1},
  {"code":"PRODUCT_DESIGN","name":"产品与设计","parent":null,"description":"产品、交互、视觉与用户研究","sort":2,"enabled":1},
  {"code":"OPERATIONS","name":"运营","parent":null,"description":"内容、活动、用户与增长","sort":3,"enabled":1},
  {"code":"MARKETING_SALES","name":"市场与销售","parent":null,"description":"市场、品牌、销售与客户经营","sort":4,"enabled":1},
  {"code":"CORPORATE","name":"职能支持","parent":null,"description":"人力、财务、法务、行政等","sort":5,"enabled":1},
  {"code":"SUPPLY_CHAIN","name":"供应链与制造","parent":null,"description":"采购、物流、生产、质量","sort":6,"enabled":1},
  {"code":"EDUCATION_HEALTH","name":"教育与医疗","parent":null,"description":"教学、课程、医疗与健康服务","sort":7,"enabled":1},
  {"code":"FINANCE","name":"金融与投资","parent":null,"description":"金融分析、投资、风控与财务","sort":8,"enabled":1},
  {"code":"OTHER","name":"其他与待归类","parent":null,"description":"暂时无法归类的岗位","sort":9,"enabled":1}
]';

INSERT INTO career_directions (code, name, parent_code, description, sort_no, enabled)
SELECT x.code, x.name, x.parent_code, x.description, x.sort_no, x.enabled
FROM JSON_TABLE(@families, '$[*]' COLUMNS (
  code VARCHAR(32) PATH '$.code',
  name VARCHAR(64) PATH '$.name',
  parent_code VARCHAR(32) PATH '$.parent',
  description VARCHAR(255) PATH '$.description',
  sort_no INT PATH '$.sort',
  enabled TINYINT PATH '$.enabled'
)) x
ON DUPLICATE KEY UPDATE
  name = VALUES(name), parent_code = VALUES(parent_code), description = VALUES(description),
  sort_no = VALUES(sort_no), enabled = VALUES(enabled), updated_at = CURRENT_TIMESTAMP(3);

UPDATE career_directions SET parent_code = 'TECH'
WHERE code IN ('BACKEND','FULLSTACK','FRONTEND','AI_APP','DATA_ENGINEER','DATA_ANALYST','TEST_DEV');
UPDATE career_directions SET parent_code = 'PRODUCT_DESIGN' WHERE code = 'PRODUCT';
UPDATE career_directions SET parent_code = 'OPERATIONS' WHERE code = 'OPERATION';

-- 2. 跨行业能力
SET @capabilities = '[
  {"code":"programming_fundamentals","name":"编程基础","category":"TECH"},
  {"code":"database","name":"数据库基础","category":"TECH"},
  {"code":"troubleshooting","name":"故障排查","category":"ENGINEERING"},
  {"code":"marketing","name":"市场营销","category":"DOMAIN"},
  {"code":"sales","name":"销售与客户开发","category":"DOMAIN"},
  {"code":"crm","name":"客户关系管理","category":"TOOL"},
  {"code":"negotiation","name":"商务谈判","category":"SOFT"},
  {"code":"customer_service","name":"客户服务","category":"DOMAIN"},
  {"code":"hr_management","name":"人力资源管理","category":"DOMAIN"},
  {"code":"recruiting","name":"招聘","category":"DOMAIN"},
  {"code":"finance_accounting","name":"财务与会计","category":"DOMAIN"},
  {"code":"legal_compliance","name":"法务与合规","category":"DOMAIN"},
  {"code":"administration","name":"行政管理","category":"DOMAIN"},
  {"code":"procurement","name":"采购","category":"DOMAIN"},
  {"code":"supply_chain","name":"供应链与物流","category":"DOMAIN"},
  {"code":"manufacturing","name":"生产与制造","category":"DOMAIN"},
  {"code":"quality_management","name":"质量管理","category":"DOMAIN"},
  {"code":"teaching","name":"教学与课程","category":"DOMAIN"},
  {"code":"healthcare","name":"医疗与健康","category":"DOMAIN"},
  {"code":"finance_analysis","name":"金融与财务分析","category":"DOMAIN"},
  {"code":"risk_control","name":"风险控制","category":"DOMAIN"},
  {"code":"investment","name":"投资与投研","category":"DOMAIN"}
]';

INSERT INTO capability_taxonomy (code, name, category, enabled)
SELECT x.code, x.name, x.category, 1
FROM JSON_TABLE(@capabilities, '$[*]' COLUMNS (
  code VARCHAR(64) PATH '$.code',
  name VARCHAR(64) PATH '$.name',
  category VARCHAR(24) PATH '$.category'
)) x
ON DUPLICATE KEY UPDATE
  name = VALUES(name), category = VALUES(category), enabled = 1, updated_at = CURRENT_TIMESTAMP(3);

-- 3. 跨行业别名
SET @aliases = '[
  {"capability":"programming_fundamentals","alias":"编程基础","normalized":"编程基础"},
  {"capability":"programming_fundamentals","alias":"数据结构","normalized":"数据结构"},
  {"capability":"programming_fundamentals","alias":"算法基础","normalized":"算法基础"},
  {"capability":"database","alias":"数据库","normalized":"数据库"},
  {"capability":"troubleshooting","alias":"故障排查","normalized":"故障排查"},
  {"capability":"troubleshooting","alias":"线上排查","normalized":"线上排查"},
  {"capability":"marketing","alias":"市场营销","normalized":"市场营销"},
  {"capability":"marketing","alias":"市场推广","normalized":"市场推广"},
  {"capability":"marketing","alias":"品牌营销","normalized":"品牌营销"},
  {"capability":"marketing","alias":"投放","normalized":"投放"},
  {"capability":"sales","alias":"销售","normalized":"销售"},
  {"capability":"sales","alias":"客户开发","normalized":"客户开发"},
  {"capability":"sales","alias":"商务拓展","normalized":"商务拓展"},
  {"capability":"sales","alias":"bd","normalized":"bd"},
  {"capability":"crm","alias":"crm","normalized":"crm"},
  {"capability":"crm","alias":"客户关系管理","normalized":"客户关系管理"},
  {"capability":"negotiation","alias":"商务谈判","normalized":"商务谈判"},
  {"capability":"negotiation","alias":"谈判","normalized":"谈判"},
  {"capability":"customer_service","alias":"客户服务","normalized":"客户服务"},
  {"capability":"customer_service","alias":"客服","normalized":"客服"},
  {"capability":"customer_service","alias":"投诉处理","normalized":"投诉处理"},
  {"capability":"hr_management","alias":"人力资源","normalized":"人力资源"},
  {"capability":"hr_management","alias":"hrm","normalized":"hrm"},
  {"capability":"hr_management","alias":"员工关系","normalized":"员工关系"},
  {"capability":"recruiting","alias":"招聘","normalized":"招聘"},
  {"capability":"recruiting","alias":"招聘管理","normalized":"招聘管理"},
  {"capability":"finance_accounting","alias":"财务","normalized":"财务"},
  {"capability":"finance_accounting","alias":"会计","normalized":"会计"},
  {"capability":"finance_accounting","alias":"总账","normalized":"总账"},
  {"capability":"finance_accounting","alias":"税务","normalized":"税务"},
  {"capability":"legal_compliance","alias":"法务","normalized":"法务"},
  {"capability":"legal_compliance","alias":"合规","normalized":"合规"},
  {"capability":"legal_compliance","alias":"合同审核","normalized":"合同审核"},
  {"capability":"administration","alias":"行政","normalized":"行政"},
  {"capability":"administration","alias":"行政管理","normalized":"行政管理"},
  {"capability":"procurement","alias":"采购","normalized":"采购"},
  {"capability":"procurement","alias":"供应商管理","normalized":"供应商管理"},
  {"capability":"supply_chain","alias":"供应链","normalized":"供应链"},
  {"capability":"supply_chain","alias":"物流","normalized":"物流"},
  {"capability":"supply_chain","alias":"仓储","normalized":"仓储"},
  {"capability":"manufacturing","alias":"生产","normalized":"生产"},
  {"capability":"manufacturing","alias":"制造","normalized":"制造"},
  {"capability":"manufacturing","alias":"工艺","normalized":"工艺"},
  {"capability":"quality_management","alias":"质量管理","normalized":"质量管理"},
  {"capability":"quality_management","alias":"qc","normalized":"qc"},
  {"capability":"quality_management","alias":"质量控制","normalized":"质量控制"},
  {"capability":"teaching","alias":"教学","normalized":"教学"},
  {"capability":"teaching","alias":"授课","normalized":"授课"},
  {"capability":"teaching","alias":"课程设计","normalized":"课程设计"},
  {"capability":"healthcare","alias":"医疗","normalized":"医疗"},
  {"capability":"healthcare","alias":"临床","normalized":"临床"},
  {"capability":"healthcare","alias":"护理","normalized":"护理"},
  {"capability":"healthcare","alias":"健康管理","normalized":"健康管理"},
  {"capability":"finance_analysis","alias":"财务分析","normalized":"财务分析"},
  {"capability":"finance_analysis","alias":"金融分析","normalized":"金融分析"},
  {"capability":"finance_analysis","alias":"投资分析","normalized":"投资分析"},
  {"capability":"risk_control","alias":"风控","normalized":"风控"},
  {"capability":"risk_control","alias":"风险控制","normalized":"风险控制"},
  {"capability":"investment","alias":"投资","normalized":"投资"},
  {"capability":"investment","alias":"投研","normalized":"投研"}
]';

INSERT IGNORE INTO capability_aliases (capability_id, alias, normalized_alias)
SELECT c.id, x.alias, x.normalized
FROM JSON_TABLE(@aliases, '$[*]' COLUMNS (
  capability VARCHAR(64) PATH '$.capability',
  alias VARCHAR(128) PATH '$.alias',
  normalized VARCHAR(128) PATH '$.normalized'
)) x
JOIN capability_taxonomy c ON c.code = x.capability;

-- 4. 职业大类基线
DELETE FROM direction_capabilities
WHERE source = 'BASELINE'
  AND direction_code IN ('TECH','PRODUCT_DESIGN','OPERATIONS','MARKETING_SALES','CORPORATE',
                         'SUPPLY_CHAIN','EDUCATION_HEALTH','FINANCE','OTHER');

SET @mappings = '[
  {"direction":"TECH","capability":"programming_fundamentals","tier":"CORE","weight":3,"sort":1},
  {"direction":"TECH","capability":"database","tier":"CORE","weight":3,"sort":2},
  {"direction":"TECH","capability":"git","tier":"CORE","weight":3,"sort":3},
  {"direction":"TECH","capability":"linux","tier":"IMPORTANT","weight":1,"sort":4},
  {"direction":"TECH","capability":"system_design","tier":"IMPORTANT","weight":1,"sort":5},
  {"direction":"TECH","capability":"troubleshooting","tier":"IMPORTANT","weight":1,"sort":6},

  {"direction":"PRODUCT_DESIGN","capability":"requirement_analysis","tier":"CORE","weight":3,"sort":1},
  {"direction":"PRODUCT_DESIGN","capability":"user_research","tier":"CORE","weight":3,"sort":2},
  {"direction":"PRODUCT_DESIGN","capability":"prototype","tier":"CORE","weight":3,"sort":3},
  {"direction":"PRODUCT_DESIGN","capability":"product_metrics","tier":"IMPORTANT","weight":1,"sort":4},
  {"direction":"PRODUCT_DESIGN","capability":"business_analysis","tier":"IMPORTANT","weight":1,"sort":5},
  {"direction":"PRODUCT_DESIGN","capability":"communication","tier":"IMPORTANT","weight":1,"sort":6},

  {"direction":"OPERATIONS","capability":"content_operation","tier":"CORE","weight":3,"sort":1},
  {"direction":"OPERATIONS","capability":"user_growth","tier":"CORE","weight":3,"sort":2},
  {"direction":"OPERATIONS","capability":"event_planning","tier":"CORE","weight":3,"sort":3},
  {"direction":"OPERATIONS","capability":"metrics","tier":"IMPORTANT","weight":1,"sort":4},
  {"direction":"OPERATIONS","capability":"business_analysis","tier":"IMPORTANT","weight":1,"sort":5},
  {"direction":"OPERATIONS","capability":"communication","tier":"IMPORTANT","weight":1,"sort":6},

  {"direction":"MARKETING_SALES","capability":"marketing","tier":"CORE","weight":3,"sort":1},
  {"direction":"MARKETING_SALES","capability":"sales","tier":"CORE","weight":3,"sort":2},
  {"direction":"MARKETING_SALES","capability":"crm","tier":"IMPORTANT","weight":1,"sort":3},
  {"direction":"MARKETING_SALES","capability":"negotiation","tier":"IMPORTANT","weight":1,"sort":4},
  {"direction":"MARKETING_SALES","capability":"customer_service","tier":"IMPORTANT","weight":1,"sort":5},
  {"direction":"MARKETING_SALES","capability":"communication","tier":"IMPORTANT","weight":1,"sort":6},

  {"direction":"CORPORATE","capability":"hr_management","tier":"CORE","weight":3,"sort":1},
  {"direction":"CORPORATE","capability":"recruiting","tier":"CORE","weight":3,"sort":2},
  {"direction":"CORPORATE","capability":"finance_accounting","tier":"IMPORTANT","weight":1,"sort":3},
  {"direction":"CORPORATE","capability":"legal_compliance","tier":"IMPORTANT","weight":1,"sort":4},
  {"direction":"CORPORATE","capability":"administration","tier":"IMPORTANT","weight":1,"sort":5},
  {"direction":"CORPORATE","capability":"communication","tier":"IMPORTANT","weight":1,"sort":6},

  {"direction":"SUPPLY_CHAIN","capability":"procurement","tier":"CORE","weight":3,"sort":1},
  {"direction":"SUPPLY_CHAIN","capability":"supply_chain","tier":"CORE","weight":3,"sort":2},
  {"direction":"SUPPLY_CHAIN","capability":"quality_management","tier":"IMPORTANT","weight":1,"sort":3},
  {"direction":"SUPPLY_CHAIN","capability":"manufacturing","tier":"IMPORTANT","weight":1,"sort":4},
  {"direction":"SUPPLY_CHAIN","capability":"excel","tier":"IMPORTANT","weight":1,"sort":5},
  {"direction":"SUPPLY_CHAIN","capability":"communication","tier":"IMPORTANT","weight":1,"sort":6},

  {"direction":"EDUCATION_HEALTH","capability":"teaching","tier":"CORE","weight":3,"sort":1},
  {"direction":"EDUCATION_HEALTH","capability":"healthcare","tier":"CORE","weight":3,"sort":2},
  {"direction":"EDUCATION_HEALTH","capability":"communication","tier":"IMPORTANT","weight":1,"sort":3},
  {"direction":"EDUCATION_HEALTH","capability":"user_research","tier":"IMPORTANT","weight":1,"sort":4},

  {"direction":"FINANCE","capability":"finance_analysis","tier":"CORE","weight":3,"sort":1},
  {"direction":"FINANCE","capability":"risk_control","tier":"CORE","weight":3,"sort":2},
  {"direction":"FINANCE","capability":"finance_accounting","tier":"IMPORTANT","weight":1,"sort":3},
  {"direction":"FINANCE","capability":"investment","tier":"IMPORTANT","weight":1,"sort":4},
  {"direction":"FINANCE","capability":"excel","tier":"IMPORTANT","weight":1,"sort":5},
  {"direction":"FINANCE","capability":"communication","tier":"IMPORTANT","weight":1,"sort":6},

  {"direction":"OTHER","capability":"communication","tier":"CORE","weight":3,"sort":1},
  {"direction":"OTHER","capability":"excel","tier":"IMPORTANT","weight":1,"sort":2},
  {"direction":"OTHER","capability":"project_management","tier":"IMPORTANT","weight":1,"sort":3},
  {"direction":"OTHER","capability":"business_analysis","tier":"IMPORTANT","weight":1,"sort":4}
]';

INSERT INTO direction_capabilities
  (direction_code, capability_id, tier, weight, seniority, source, sort_no, enabled)
SELECT x.direction, c.id, x.tier, x.weight, 'ALL', 'BASELINE', x.sort, 1
FROM JSON_TABLE(@mappings, '$[*]' COLUMNS (
  direction VARCHAR(32) PATH '$.direction',
  capability VARCHAR(64) PATH '$.capability',
  tier VARCHAR(16) PATH '$.tier',
  weight DECIMAL(4,2) PATH '$.weight',
  sort INT PATH '$.sort'
)) x
JOIN capability_taxonomy c ON c.code = x.capability;

SELECT
  (SELECT COUNT(*) FROM career_directions) AS directions,
  (SELECT COUNT(*) FROM capability_taxonomy) AS capabilities,
  (SELECT COUNT(*) FROM capability_aliases) AS aliases,
  (SELECT COUNT(*) FROM direction_capabilities WHERE source = 'BASELINE') AS baseline_mappings;
