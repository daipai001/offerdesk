-- 匹配引擎能力/别名补充（2026-11-09）
-- 目标：把岗位 JD 里常见的“前后端开发、AI 工具、学习能力、自驱”等说法
-- 映射到能力字典，减少因词表缺失导致的 UNKNOWN。可重复执行。

SET NAMES utf8mb4;

-- 1. 补充能力字典
SET @extra_capabilities = '[
  {"code":"golang","name":"Go","category":"TECH"},
  {"code":"machine_learning","name":"机器学习","category":"AI"},
  {"code":"ai_tools","name":"AI 工具","category":"AI"},
  {"code":"learning_agility","name":"学习能力","category":"SOFT"},
  {"code":"self_driven","name":"自驱力","category":"SOFT"},
  {"code":"ownership","name":"责任心","category":"SOFT"}
]';

INSERT INTO capability_taxonomy (code, name, category, enabled)
SELECT x.code, x.name, x.category, 1
FROM JSON_TABLE(@extra_capabilities, '$[*]' COLUMNS (
  code VARCHAR(64) PATH '$.code',
  name VARCHAR(64) PATH '$.name',
  category VARCHAR(24) PATH '$.category'
)) x
ON DUPLICATE KEY UPDATE
  name = VALUES(name), category = VALUES(category), enabled = 1,
  updated_at = CURRENT_TIMESTAMP(3);

-- 2. 补充别名（normalized_alias 全局唯一，INSERT IGNORE 保证幂等）
SET @match_aliases = '[
  {"capability":"programming_fundamentals","alias":"前后端开发","normalized":"前后端开发"},
  {"capability":"programming_fundamentals","alias":"全栈开发","normalized":"全栈开发"},
  {"capability":"programming_fundamentals","alias":"系统开发","normalized":"系统开发"},
  {"capability":"programming_fundamentals","alias":"后端开发","normalized":"后端开发"},
  {"capability":"programming_fundamentals","alias":"服务端开发","normalized":"服务端开发"},
  {"capability":"programming_fundamentals","alias":"主流框架","normalized":"主流框架"},
  {"capability":"programming_fundamentals","alias":"算法","normalized":"算法"},
  {"capability":"business_analysis","alias":"业务需求","normalized":"业务需求"},
  {"capability":"business_analysis","alias":"业务理解","normalized":"业务理解"},
  {"capability":"business_analysis","alias":"业务方案","normalized":"业务方案"},
  {"capability":"requirement_analysis","alias":"需求理解","normalized":"需求理解"},
  {"capability":"requirement_analysis","alias":"技术方案","normalized":"技术方案"},
  {"capability":"requirement_analysis","alias":"方案落地","normalized":"方案落地"},
  {"capability":"llm_api","alias":"AI相关开发","normalized":"ai相关开发"},
  {"capability":"ai_tools","alias":"AI工具","normalized":"ai工具"},
  {"capability":"ai_tools","alias":"AI编程","normalized":"ai编程"},
  {"capability":"ai_tools","alias":"AI编程助手","normalized":"ai编程助手"},
  {"capability":"ai_tools","alias":"Claude Code","normalized":"claude code"},
  {"capability":"ai_tools","alias":"Codex","normalized":"codex"},
  {"capability":"ai_tools","alias":"代码生成","normalized":"代码生成"},
  {"capability":"prompt_engineering","alias":"提示词工程","normalized":"提示词工程"},
  {"capability":"agent","alias":"智能体开发","normalized":"智能体开发"},
  {"capability":"rag","alias":"检索增强生成","normalized":"检索增强生成"},
  {"capability":"communication","alias":"团队合作","normalized":"团队合作"},
  {"capability":"communication","alias":"沟通表达","normalized":"沟通表达"},
  {"capability":"frontend_engineering","alias":"前端知识","normalized":"前端知识"},
  {"capability":"frontend_engineering","alias":"前端开发","normalized":"前端开发"},
  {"capability":"golang","alias":"go","normalized":"go"},
  {"capability":"golang","alias":"golang","normalized":"golang"},
  {"capability":"machine_learning","alias":"机器学习","normalized":"机器学习"},
  {"capability":"machine_learning","alias":"ML","normalized":"ml"},
  {"capability":"learning_agility","alias":"学习能力","normalized":"学习能力"},
  {"capability":"learning_agility","alias":"快速学习","normalized":"快速学习"},
  {"capability":"learning_agility","alias":"自学能力","normalized":"自学能力"},
  {"capability":"learning_agility","alias":"好奇心","normalized":"好奇心"},
  {"capability":"learning_agility","alias":"热情","normalized":"热情"},
  {"capability":"self_driven","alias":"自驱","normalized":"自驱"},
  {"capability":"self_driven","alias":"自我驱动","normalized":"自我驱动"},
  {"capability":"self_driven","alias":"主动性","normalized":"主动性"},
  {"capability":"ownership","alias":"责任心","normalized":"责任心"},
  {"capability":"ownership","alias":"责任感","normalized":"责任感"},
  {"capability":"ownership","alias":"抗压","normalized":"抗压"}
]';

INSERT IGNORE INTO capability_aliases (capability_id, alias, normalized_alias)
SELECT c.id, x.alias, x.normalized
FROM JSON_TABLE(@match_aliases, '$[*]' COLUMNS (
  capability VARCHAR(64) PATH '$.capability',
  alias VARCHAR(128) PATH '$.alias',
  normalized VARCHAR(128) PATH '$.normalized'
)) x
JOIN capability_taxonomy c ON c.code = x.capability;

SELECT COUNT(*) AS capability_count FROM capability_taxonomy;
SELECT COUNT(*) AS alias_count FROM capability_aliases;
