-- 岗位能力别名补充（2026-11-03）。
-- 来源：12 个已解析岗位的人工核对，补齐“竞品调研 / 看板 / 活动执行”等常见写法。
-- 可重复执行。

SET NAMES utf8mb4;

SET @aliases = '[
  {"capability":"competitive_analysis","alias":"竞品调研","normalized":"竞品调研"},
  {"capability":"visualization","alias":"看板","normalized":"看板"},
  {"capability":"visualization","alias":"经营看板","normalized":"经营看板"},
  {"capability":"visualization","alias":"数据看板","normalized":"数据看板"},
  {"capability":"event_planning","alias":"活动执行","normalized":"活动执行"},
  {"capability":"business_analysis","alias":"数据洞察","normalized":"数据洞察"},
  {"capability":"high_concurrency","alias":"分布式系统","normalized":"分布式系统"},
  {"capability":"high_concurrency","alias":"分布式","normalized":"分布式"},
  {"capability":"project_management","alias":"版本迭代","normalized":"版本迭代"},
  {"capability":"requirement_analysis","alias":"需求调研","normalized":"需求调研"},
  {"capability":"user_research","alias":"用户调研","normalized":"用户调研"},
  {"capability":"data_warehouse","alias":"数据建模","normalized":"数据建模"},
  {"capability":"business_analysis","alias":"数据分析","normalized":"数据分析"},
  {"capability":"business_analysis","alias":"经营分析","normalized":"经营分析"},
  {"capability":"event_planning","alias":"品牌活动","normalized":"品牌活动"},
  {"capability":"hr_management","alias":"薪酬绩效","normalized":"薪酬绩效"},
  {"capability":"finance_accounting","alias":"预算管理","normalized":"预算管理"},
  {"capability":"risk_control","alias":"信用审核","normalized":"信用审核"}
]';

INSERT IGNORE INTO capability_aliases (capability_id, alias, normalized_alias)
SELECT c.id, x.alias, x.normalized
FROM JSON_TABLE(@aliases, '$[*]' COLUMNS (
  capability VARCHAR(64) PATH '$.capability',
  alias VARCHAR(128) PATH '$.alias',
  normalized VARCHAR(128) PATH '$.normalized'
)) x
JOIN capability_taxonomy c ON c.code = x.capability;

SELECT COUNT(*) AS alias_count FROM capability_aliases;
