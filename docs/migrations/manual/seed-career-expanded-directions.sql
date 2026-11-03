-- 扩展职业方向：为市场、职能、供应链、教育医疗、金融、设计、其他提供通用方向。
-- 目的：让非技术岗位也能走“职业大类 → 细分方向 → 岗位”，不再全部落入“方向待确认”。
-- 方向级基线暂不单独维护，读取时自动回退职业大类基线。

SET NAMES utf8mb4;

SET @directions = '[
  {"code":"MARKETING","name":"市场与品牌","parent":"MARKETING_SALES","description":"市场、品牌、营销、投放与公关","sort":21},
  {"code":"SALES","name":"销售与客户","parent":"MARKETING_SALES","description":"销售、客户经理、渠道与商务拓展","sort":22},
  {"code":"HR","name":"人力资源","parent":"CORPORATE","description":"招聘、员工关系、薪酬绩效与组织发展","sort":23},
  {"code":"LEGAL_ADMIN","name":"法务与行政","parent":"CORPORATE","description":"法务、合规、行政与办公支持","sort":24},
  {"code":"PROCUREMENT","name":"采购与供应链","parent":"SUPPLY_CHAIN","description":"采购、供应商、物流、仓储与供应链","sort":25},
  {"code":"QUALITY_MFG","name":"质量与制造","parent":"SUPPLY_CHAIN","description":"质量管理、生产、制造与工艺","sort":26},
  {"code":"TEACHING","name":"教学与课程","parent":"EDUCATION_HEALTH","description":"教师、教研、课程设计与培训","sort":27},
  {"code":"HEALTHCARE","name":"医疗与健康","parent":"EDUCATION_HEALTH","description":"临床、护理、健康管理与医疗服务","sort":28},
  {"code":"FINANCE_ANALYSIS","name":"金融与财务分析","parent":"FINANCE","description":"金融分析、财务、会计、投资与投研","sort":29},
  {"code":"RISK","name":"风险控制","parent":"FINANCE","description":"风控、信用审核、合规与风险策略","sort":30},
  {"code":"DESIGN","name":"产品与设计","parent":"PRODUCT_DESIGN","description":"UI、UX、交互、视觉与用户研究","sort":31},
  {"code":"GENERAL","name":"其他岗位","parent":"OTHER","description":"暂时无法细分的岗位","sort":32}
]';

INSERT INTO career_directions (code, name, parent_code, description, sort_no, enabled)
SELECT x.code, x.name, x.parent, x.description, x.sort, 1
FROM JSON_TABLE(@directions, '$[*]' COLUMNS (
  code VARCHAR(32) PATH '$.code',
  name VARCHAR(64) PATH '$.name',
  parent VARCHAR(32) PATH '$.parent',
  description VARCHAR(255) PATH '$.description',
  sort INT PATH '$.sort'
)) x
ON DUPLICATE KEY UPDATE
  name = VALUES(name), parent_code = VALUES(parent_code), description = VALUES(description),
  sort_no = VALUES(sort_no), enabled = 1, updated_at = CURRENT_TIMESTAMP(3);

SELECT code, name, parent_code, sort_no FROM career_directions ORDER BY sort_no;

-- 新方向的基线标签：只维护 2 个核心 + 2 个重要，避免每个方向都人工穷举。
DELETE FROM direction_capabilities
WHERE source = 'BASELINE'
  AND direction_code IN ('MARKETING','SALES','HR','LEGAL_ADMIN','PROCUREMENT',
                         'QUALITY_MFG','TEACHING','HEALTHCARE','FINANCE_ANALYSIS',
                         'RISK','DESIGN','GENERAL');

SET @mappings = '[
  {"direction":"MARKETING","capability":"marketing","tier":"CORE","sort":1},
  {"direction":"MARKETING","capability":"communication","tier":"CORE","sort":2},
  {"direction":"MARKETING","capability":"metrics","tier":"IMPORTANT","sort":3},
  {"direction":"MARKETING","capability":"business_analysis","tier":"IMPORTANT","sort":4},

  {"direction":"SALES","capability":"sales","tier":"CORE","sort":1},
  {"direction":"SALES","capability":"communication","tier":"CORE","sort":2},
  {"direction":"SALES","capability":"crm","tier":"IMPORTANT","sort":3},
  {"direction":"SALES","capability":"negotiation","tier":"IMPORTANT","sort":4},

  {"direction":"HR","capability":"hr_management","tier":"CORE","sort":1},
  {"direction":"HR","capability":"recruiting","tier":"CORE","sort":2},
  {"direction":"HR","capability":"legal_compliance","tier":"IMPORTANT","sort":3},
  {"direction":"HR","capability":"communication","tier":"IMPORTANT","sort":4},

  {"direction":"LEGAL_ADMIN","capability":"legal_compliance","tier":"CORE","sort":1},
  {"direction":"LEGAL_ADMIN","capability":"administration","tier":"CORE","sort":2},
  {"direction":"LEGAL_ADMIN","capability":"finance_accounting","tier":"IMPORTANT","sort":3},
  {"direction":"LEGAL_ADMIN","capability":"communication","tier":"IMPORTANT","sort":4},

  {"direction":"PROCUREMENT","capability":"procurement","tier":"CORE","sort":1},
  {"direction":"PROCUREMENT","capability":"supply_chain","tier":"CORE","sort":2},
  {"direction":"PROCUREMENT","capability":"negotiation","tier":"IMPORTANT","sort":3},
  {"direction":"PROCUREMENT","capability":"excel","tier":"IMPORTANT","sort":4},

  {"direction":"QUALITY_MFG","capability":"quality_management","tier":"CORE","sort":1},
  {"direction":"QUALITY_MFG","capability":"manufacturing","tier":"CORE","sort":2},
  {"direction":"QUALITY_MFG","capability":"excel","tier":"IMPORTANT","sort":3},
  {"direction":"QUALITY_MFG","capability":"communication","tier":"IMPORTANT","sort":4},

  {"direction":"TEACHING","capability":"teaching","tier":"CORE","sort":1},
  {"direction":"TEACHING","capability":"communication","tier":"CORE","sort":2},
  {"direction":"TEACHING","capability":"user_research","tier":"IMPORTANT","sort":3},
  {"direction":"TEACHING","capability":"project_management","tier":"IMPORTANT","sort":4},

  {"direction":"HEALTHCARE","capability":"healthcare","tier":"CORE","sort":1},
  {"direction":"HEALTHCARE","capability":"communication","tier":"CORE","sort":2},
  {"direction":"HEALTHCARE","capability":"user_research","tier":"IMPORTANT","sort":3},

  {"direction":"FINANCE_ANALYSIS","capability":"finance_analysis","tier":"CORE","sort":1},
  {"direction":"FINANCE_ANALYSIS","capability":"finance_accounting","tier":"CORE","sort":2},
  {"direction":"FINANCE_ANALYSIS","capability":"excel","tier":"IMPORTANT","sort":3},
  {"direction":"FINANCE_ANALYSIS","capability":"business_analysis","tier":"IMPORTANT","sort":4},

  {"direction":"RISK","capability":"risk_control","tier":"CORE","sort":1},
  {"direction":"RISK","capability":"finance_analysis","tier":"CORE","sort":2},
  {"direction":"RISK","capability":"legal_compliance","tier":"IMPORTANT","sort":3},
  {"direction":"RISK","capability":"excel","tier":"IMPORTANT","sort":4},

  {"direction":"DESIGN","capability":"prototype","tier":"CORE","sort":1},
  {"direction":"DESIGN","capability":"user_research","tier":"CORE","sort":2},
  {"direction":"DESIGN","capability":"communication","tier":"IMPORTANT","sort":3},
  {"direction":"DESIGN","capability":"product_metrics","tier":"IMPORTANT","sort":4},

  {"direction":"GENERAL","capability":"communication","tier":"CORE","sort":1},
  {"direction":"GENERAL","capability":"excel","tier":"CORE","sort":2},
  {"direction":"GENERAL","capability":"project_management","tier":"IMPORTANT","sort":3},
  {"direction":"GENERAL","capability":"business_analysis","tier":"IMPORTANT","sort":4}
]';

INSERT INTO direction_capabilities
  (direction_code, capability_id, tier, weight, seniority, source, sort_no, enabled)
SELECT x.direction, c.id, x.tier, CASE x.tier WHEN 'CORE' THEN 3 ELSE 1 END,
       'ALL', 'BASELINE', x.sort, 1
FROM JSON_TABLE(@mappings, '$[*]' COLUMNS (
  direction VARCHAR(32) PATH '$.direction',
  capability VARCHAR(64) PATH '$.capability',
  tier VARCHAR(16) PATH '$.tier',
  sort INT PATH '$.sort'
)) x
JOIN capability_taxonomy c ON c.code = x.capability;

SELECT COUNT(*) AS expanded_baseline
FROM direction_capabilities
WHERE source = 'BASELINE'
  AND direction_code IN ('MARKETING','SALES','HR','LEGAL_ADMIN','PROCUREMENT',
                         'QUALITY_MFG','TEACHING','HEALTHCARE','FINANCE_ANALYSIS',
                         'RISK','DESIGN','GENERAL');
