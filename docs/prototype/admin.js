(() => {
'use strict';

/* ============================================================
   OfferDesk Ops · 运营管理后台（可操作原型）
   管理员视角：用户 / 解析 / 匹配 / 规则 / 审计 / 数据工单 / 设置
   约束：不展示用户简历与 JD 全文；删除工单按冷静期处理
   ============================================================ */

const STORE_KEY = 'offerdesk_admin_v1';
const STORE_VERSION = 2;
const PAGE_SIZE = 8;

const $ = (sel, root = document) => root.querySelector(sel);
const $$ = (sel, root = document) => [...root.querySelectorAll(sel)];
const esc = value => String(value ?? '').replace(/[&<>"']/g, ch => ({
  '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;'
}[ch]));
const pad = n => String(n).padStart(2, '0');
const todayISO = () => {
  const d = new Date();
  return `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())}`;
};
const addDaysISO = n => {
  const d = new Date();
  d.setDate(d.getDate() + Number(n || 0));
  return `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())}`;
};
const at = (offset, time) => `${addDaysISO(offset)} ${time || '10:00'}`;
const fmtDate = value => {
  if (!value) return '—';
  const parts = String(value).slice(0, 10).split('-');
  return parts.length === 3 ? `${parts[1]}-${parts[2]}` : String(value);
};
const fmtDateTime = value => {
  if (!value) return '—';
  const text = String(value);
  return text.length >= 16 ? `${fmtDate(text)} ${text.slice(11, 16)}` : text;
};
const nowTime = () => {
  const d = new Date();
  return `${pad(d.getHours())}:${pad(d.getMinutes())}`;
};
const uid = prefix => `${prefix || 'x'}_${Date.now().toString(36)}_${Math.random().toString(36).slice(2, 6)}`;
const percent = value => `${(Number(value || 0) * 100).toFixed(1)}%`;
// 匹配分固定按 70% 要求覆盖 + 30% 硬门槛计算，示例数据不得手写分数
const formulaScore = (coverage, gate) => Math.max(0, Math.min(100,
  Math.round(Number(coverage || 0) * 70 + Number(gate || 0) * 30)));
function normalizeMatchScores(target) {
  (target.matches || []).forEach(item => {
    item.rawScore = formulaScore(item.coverage, item.gate);
    item.score = item.capScore ?? item.rawScore;
  });
  return target;
}
// 清理后的工单 user_id 为 null，只展示脱敏标签，不再关联用户详情
const isAnonymousRequest = item => item.userId == null;
const requestUserLabel = item => isAnonymousRequest(item) ? '已匿名用户' : (item.user || '—');
function normalizeRequestData(target) {
  (target.exports || []).forEach(item => {
    if (!['JSON', 'CSV'].includes(item.format)) item.format = 'CSV';
    const owner = (target.users || []).find(user => user.id === item.userId);
    if (owner && owner.status === 'DELETED') {
      item.userId = null;
      item.user = null;
    }
  });
  (target.deletions || []).forEach(item => {
    if (item.status === 'PURGED') {
      item.userId = null;
      item.user = null;
    }
  });
  return target;
}

const USER_STATUS = { ACTIVE: '正常', DISABLED: '已禁用', PENDING_DELETE: '待删除', DELETED: '已删除' };
const USER_STATUS_CLASS = { ACTIVE: 'green', DISABLED: 'red', PENDING_DELETE: 'orange', DELETED: 'neutral' };
const PARSE_STATUS = { DONE: '成功', FAILED: '失败', TIMEOUT: '超时', RUNNING: '进行中' };
const PARSE_STATUS_CLASS = { DONE: 'green', FAILED: 'red', TIMEOUT: 'orange', RUNNING: 'blue' };
const PARSE_ERROR = {
  MODEL_TIMEOUT: '模型超时', JSON_INVALID: 'JSON 非法', LOW_CONFIDENCE: '低置信度',
  RATE_LIMIT: '限流', NETWORK: '网络错误', NONE: '无'
};
const REVIEW_STATUS = { PENDING: '待复核', REVIEWED: '已复核', FLAGGED: '已标记' };
const REVIEW_STATUS_CLASS = { PENDING: 'orange', REVIEWED: 'green', FLAGGED: 'red' };
const RULE_STATUS = { PUBLISHED: '已发布', DRAFT: '草稿', ARCHIVED: '已归档' };
const RULE_STATUS_CLASS = { PUBLISHED: 'green', DRAFT: 'blue', ARCHIVED: 'neutral' };
const REQUEST_STATUS = {
  PENDING: '排队中', RUNNING: '生成中', DONE: '可下载', DELIVERED: '已交付', FAILED: '失败', EXPIRED: '已过期',
  COOLING: '冷静期', PURGE_QUEUED: '待清理', PURGED: '已清理', CANCELED: '已撤销'
};
const REQUEST_STATUS_CLASS = {
  PENDING: 'blue', RUNNING: 'blue', DONE: 'green', DELIVERED: 'green', FAILED: 'red', EXPIRED: 'neutral',
  COOLING: 'orange', PURGE_QUEUED: 'orange', PURGED: 'neutral', CANCELED: 'neutral'
};
const ACTION_LABEL = {
  USER_DISABLE: '禁用用户', USER_ENABLE: '启用用户', EXPORT_CREATE: '创建导出',
  DELETE_REQUEST: '申请删除', DELETE_APPROVE: '批准删除', RULE_PUBLISH: '发布规则',
  PARSE_RETRY: '重试解析', MATCH_REVIEW: '复核报告', LOGIN: '登录',
  SETTINGS_UPDATE: '修改设置', RULE_ROLLBACK: '回滚规则'
};
const RESULT_CLASS = { SUCCESS: 'green', DENIED: 'orange', FAILED: 'red' };

const NAV = [
  { group: '概览', items: [{ view: 'overview', icon: '▦', label: '总览' }] },
  { group: '运营', items: [
    { view: 'users', icon: '☷', label: '用户管理', badge: 'users' },
    { view: 'parses', icon: '⌁', label: '解析任务', badge: 'parses' },
    { view: 'matches', icon: '◈', label: '匹配质量', badge: 'matches' }
  ] },
  { group: '配置', items: [
    { view: 'rules', icon: '▥', label: '规则与词典' },
    { view: 'settings', icon: '⚙', label: '系统设置' }
  ] },
  { group: '安全', items: [
    { view: 'audit', icon: '▤', label: '审计日志' },
    { view: 'requests', icon: '▣', label: '数据工单', badge: 'requests' }
  ] }
];
const VIEW_META = {
  overview: { crumb: 'OPS / 总览', title: '运营总览', sub: '系统健康、解析质量、模型成本和待处理工单。' },
  users: { crumb: 'OPS / 用户管理', title: '用户管理', sub: '账号状态、使用量和数据权利请求；不展示简历与 JD 全文。' },
  parses: { crumb: 'OPS / 解析任务', title: '解析任务', sub: '解析成功率、耗时、成本和降级原因。' },
  matches: { crumb: 'OPS / 匹配质量', title: '匹配质量', sub: '报告分数、覆盖、门槛和人工复核队列。' },
  rules: { crumb: 'OPS / 规则与词典', title: '规则与词典', sub: '岗位族规则和技能别名的版本、发布与回滚。' },
  audit: { crumb: 'OPS / 审计日志', title: '审计日志', sub: '管理员操作、资源 ID 和 request_id；不记录全文。' },
  requests: { crumb: 'OPS / 数据工单', title: '数据工单', sub: '导出与删除请求；删除必须在冷静期结束后处理。' },
  settings: { crumb: 'OPS / 系统设置', title: '系统设置', sub: '功能开关、模型降级、数据保留和管理员角色。' }
};

function seedState() {
  const users = [
    { id: 'u_1024', name: '陈同学', openid: 'oX7***9f2', status: 'ACTIVE', createdAt: at(-120, '09:20'), lastActiveAt: at(0, '09:41'), jobs: 9, apps: 8, resumeItems: 6, externalParse: true, wechat: false, pendingDeleteAt: null, note: '2026 届 · 海投期' },
    { id: 'u_1025', name: '李同学', openid: 'oY2***4a1', status: 'ACTIVE', createdAt: at(-96, '14:10'), lastActiveAt: at(0, '08:15'), jobs: 14, apps: 11, resumeItems: 8, externalParse: true, wechat: true, pendingDeleteAt: null, note: '2026 届 · 后端' },
    { id: 'u_1026', name: '王同学', openid: 'oZ8***1c7', status: 'PENDING_DELETE', createdAt: at(-80, '11:02'), lastActiveAt: at(-2, '20:31'), jobs: 5, apps: 4, resumeItems: 3, externalParse: false, wechat: false, pendingDeleteAt: at(5, '20:31'), note: '已申请删除 · 冷静期' },
    { id: 'u_1027', name: '赵同学', openid: 'oA3***7d9', status: 'ACTIVE', createdAt: at(-64, '16:45'), lastActiveAt: at(0, '10:02'), jobs: 21, apps: 18, resumeItems: 10, externalParse: true, wechat: true, pendingDeleteAt: null, note: '2026 届 · 数据方向' },
    { id: 'u_1028', name: '周同学', openid: 'oB9***2e4', status: 'DISABLED', createdAt: at(-42, '10:12'), lastActiveAt: at(-9, '18:20'), jobs: 3, apps: 2, resumeItems: 2, externalParse: false, wechat: false, pendingDeleteAt: null, note: '异常登录，已禁用' },
    { id: 'u_1029', name: '吴同学', openid: 'oC5***8f1', status: 'ACTIVE', createdAt: at(-30, '09:05'), lastActiveAt: at(0, '07:45'), jobs: 7, apps: 6, resumeItems: 5, externalParse: true, wechat: true, pendingDeleteAt: null, note: '2027 届 · 实习' },
    { id: 'u_1030', name: '郑同学', openid: 'oD1***3b6', status: 'ACTIVE', createdAt: at(-21, '13:22'), lastActiveAt: at(-1, '22:10'), jobs: 4, apps: 3, resumeItems: 4, externalParse: true, wechat: false, pendingDeleteAt: null, note: '2026 届 · 产品' },
    { id: 'u_1031', name: '孙同学', openid: 'oE6***5a2', status: 'PENDING_DELETE', createdAt: at(-17, '15:40'), lastActiveAt: at(-3, '09:12'), jobs: 2, apps: 1, resumeItems: 1, externalParse: false, wechat: false, pendingDeleteAt: at(4, '09:12'), note: '已申请删除 · 冷静期' },
    { id: 'u_1032', name: '马同学', openid: 'oF4***0c8', status: 'ACTIVE', createdAt: at(-12, '08:30'), lastActiveAt: at(0, '11:06'), jobs: 11, apps: 9, resumeItems: 7, externalParse: true, wechat: true, pendingDeleteAt: null, note: '2026 届 · 算法' },
    { id: 'u_1033', name: '朱同学', openid: 'oG7***6d3', status: 'ACTIVE', createdAt: at(-8, '17:55'), lastActiveAt: at(-1, '16:40'), jobs: 6, apps: 5, resumeItems: 4, externalParse: true, wechat: false, pendingDeleteAt: null, note: '2026 届 · 前端' },
    { id: 'u_1034', name: '胡同学', openid: 'oH2***9e5', status: 'DELETED', createdAt: at(-150, '10:20'), lastActiveAt: at(-30, '12:00'), jobs: 0, apps: 0, resumeItems: 0, externalParse: false, wechat: false, pendingDeleteAt: null, note: '冷静期结束，已清理' },
    { id: 'u_1035', name: '林同学', openid: 'oJ8***4f7', status: 'ACTIVE', createdAt: at(-3, '19:10'), lastActiveAt: at(0, '09:03'), jobs: 2, apps: 1, resumeItems: 2, externalParse: true, wechat: false, pendingDeleteAt: null, note: '新用户 · 首次使用' }
  ];

  const parses = [
    { id: 'p_8801', userId: 'u_1024', user: '陈同学', job: '字节跳动 · Java 后端', engine: 'LLM', status: 'DONE', confidence: 0.91, latency: 6800, tokens: 4200, cost: 0.42, error: 'NONE', retries: 0, createdAt: at(0, '09:12') },
    { id: 'p_8802', userId: 'u_1025', user: '李同学', job: '美团 · 后端开发', engine: 'LLM', status: 'DONE', confidence: 0.88, latency: 7200, tokens: 4600, cost: 0.46, error: 'NONE', retries: 0, createdAt: at(0, '08:51') },
    { id: 'p_8803', userId: 'u_1027', user: '赵同学', job: '快手 · Java 开发', engine: 'LLM', status: 'FAILED', confidence: 0.42, latency: 12000, tokens: 3800, cost: 0.38, error: 'MODEL_TIMEOUT', retries: 1, createdAt: at(0, '08:33') },
    { id: 'p_8804', userId: 'u_1029', user: '吴同学', job: '阿里云 · 中间件开发', engine: 'LLM', status: 'DONE', confidence: 0.94, latency: 6100, tokens: 3900, cost: 0.39, error: 'NONE', retries: 0, createdAt: at(0, '08:10') },
    { id: 'p_8805', userId: 'u_1030', user: '郑同学', job: '小红书 · 服务端', engine: 'LLM', status: 'TIMEOUT', confidence: 0.38, latency: 12000, tokens: 5100, cost: 0.51, error: 'MODEL_TIMEOUT', retries: 2, createdAt: at(-1, '21:44') },
    { id: 'p_8806', userId: 'u_1032', user: '马同学', job: '京东 · 后端开发', engine: 'RULE', status: 'DONE', confidence: 0.71, latency: 820, tokens: 0, cost: 0, error: 'NONE', retries: 0, createdAt: at(-1, '20:18') },
    { id: 'p_8807', userId: 'u_1033', user: '朱同学', job: '腾讯 · 后端开发', engine: 'LLM', status: 'DONE', confidence: 0.86, latency: 7600, tokens: 4300, cost: 0.43, error: 'NONE', retries: 0, createdAt: at(-1, '18:05') },
    { id: 'p_8808', userId: 'u_1024', user: '陈同学', job: '某创业公司 · Java 开发', engine: 'LLM', status: 'FAILED', confidence: 0.35, latency: 9800, tokens: 2600, cost: 0.26, error: 'JSON_INVALID', retries: 1, createdAt: at(-2, '16:32') },
    { id: 'p_8809', userId: 'u_1035', user: '林同学', job: '某某科技 · 后端开发', engine: 'LLM', status: 'DONE', confidence: 0.83, latency: 7000, tokens: 4100, cost: 0.41, error: 'NONE', retries: 0, createdAt: at(-2, '15:10') },
    { id: 'p_8810', userId: 'u_1025', user: '李同学', job: '百度 · 后端开发', engine: 'RULE', status: 'DONE', confidence: 0.66, latency: 760, tokens: 0, cost: 0, error: 'NONE', retries: 0, createdAt: at(-3, '11:22') }
  ];

  const matches = [
    { id: 'm_7701', userId: 'u_1024', user: '陈同学', job: '字节跳动 · Java 后端', score: 70, coverage: 0.68, gate: 0.83, evidence: 5, engine: 'Matcher 1.2', review: 'PENDING', createdAt: at(0, '09:20') },
    { id: 'm_7702', userId: 'u_1025', user: '李同学', job: '美团 · 后端开发', score: 77, coverage: 0.72, gate: 1, evidence: 6, engine: 'Matcher 1.2', review: 'REVIEWED', createdAt: at(0, '08:58') },
    { id: 'm_7703', userId: 'u_1027', user: '赵同学', job: '快手 · Java 开发', score: 71, coverage: 0.66, gate: 1, evidence: 4, engine: 'Matcher 1.2', review: 'FLAGGED', createdAt: at(0, '08:41') },
    { id: 'm_7704', userId: 'u_1029', user: '吴同学', job: '阿里云 · 中间件开发', score: 56, coverage: 0.5, gate: 0.83, evidence: 3, engine: 'Matcher 1.2', review: 'PENDING', createdAt: at(0, '08:18') },
    { id: 'm_7705', userId: 'u_1030', user: '郑同学', job: '小红书 · 服务端', score: 79, coverage: 0.71, gate: 1, evidence: 7, engine: 'Matcher 1.2', review: 'REVIEWED', createdAt: at(-1, '21:50') },
    { id: 'm_7706', userId: 'u_1032', user: '马同学', job: '京东 · 后端开发', score: 62, coverage: 0.53, gate: 0.83, evidence: 4, engine: 'Matcher 1.2', review: 'PENDING', createdAt: at(-1, '20:26') },
    { id: 'm_7707', userId: 'u_1033', user: '朱同学', job: '腾讯 · 后端开发', score: 68, coverage: 0.6, gate: 1, evidence: 5, engine: 'Matcher 1.2', review: 'FLAGGED', createdAt: at(-1, '18:12') },
    { id: 'm_7708', userId: 'u_1035', user: '林同学', job: '某某科技 · 后端开发', score: 74, coverage: 0.71, gate: 0.83, evidence: 5, engine: 'Matcher 1.2', review: 'PENDING', createdAt: at(-2, '15:18') }
  ];

  const rules = [
    { id: 'r_12', type: 'job_family', name: '岗位族规则', version: 'v12', count: 86, status: 'PUBLISHED', updatedBy: 'ops_chen', updatedAt: at(-2, '11:00'), diff: { added: ['AI 应用开发', '数据治理'], removed: ['传统运维'] } },
    { id: 'r_11', type: 'job_family', name: '岗位族规则', version: 'v11', count: 82, status: 'ARCHIVED', updatedBy: 'ops_chen', updatedAt: at(-16, '09:30'), diff: { added: ['数据治理'], removed: ['测试开发'] } },
    { id: 'r_13', type: 'job_family', name: '岗位族规则', version: 'v13', count: 88, status: 'DRAFT', updatedBy: 'ops_li', updatedAt: at(-1, '17:20'), diff: { added: ['AI 应用开发', '解决方案架构'], removed: [] } },
    { id: 'r_9', type: 'skill_alias', name: '技能别名词典', version: 'v9', count: 214, status: 'PUBLISHED', updatedBy: 'ops_li', updatedAt: at(-5, '15:10'), diff: { added: ['K8s = Kubernetes', 'MQ = 消息队列'], removed: ['ES = Elasticsearch'] } },
    { id: 'r_10', type: 'skill_alias', name: '技能别名词典', version: 'v10', count: 220, status: 'DRAFT', updatedBy: 'ops_chen', updatedAt: at(-1, '10:40'), diff: { added: ['Kafka = 消息队列', 'LLM = 大模型'], removed: [] } },
    { id: 'r_8', type: 'skill_alias', name: '技能别名词典', version: 'v8', count: 208, status: 'ARCHIVED', updatedBy: 'ops_li', updatedAt: at(-20, '11:45'), diff: { added: ['Redis = 缓存'], removed: [] } }
  ];

  const audit = [
    { id: 'a_9001', at: at(0, '09:38'), actor: 'ops_chen', role: 'OPS_ADMIN', action: 'USER_DISABLE', resource: 'user:u_1028', userId: 'u_1028', user: '周同学', requestId: 'req_7f31a2', ip: '10.0.12.8', result: 'SUCCESS' },
    { id: 'a_9002', at: at(0, '09:20'), actor: 'ops_li', role: 'OPS_VIEWER', action: 'LOGIN', resource: 'admin:ops_li', userId: null, user: '—', requestId: 'req_2c88d1', ip: '10.0.12.9', result: 'SUCCESS' },
    { id: 'a_9003', at: at(0, '09:05'), actor: 'ops_chen', role: 'OPS_ADMIN', action: 'RULE_PUBLISH', resource: 'rule:r_12', userId: null, user: '—', requestId: 'req_9a13b7', ip: '10.0.12.8', result: 'SUCCESS' },
    { id: 'a_9004', at: at(-1, '21:48'), actor: 'ops_chen', role: 'OPS_ADMIN', action: 'DELETE_REQUEST', resource: 'user:u_1026', userId: 'u_1026', user: '王同学', requestId: 'req_4e77c0', ip: '10.0.12.8', result: 'SUCCESS' },
    { id: 'a_9005', at: at(-1, '20:15'), actor: 'ops_li', role: 'OPS_VIEWER', action: 'MATCH_REVIEW', resource: 'match:m_7705', userId: 'u_1030', user: '郑同学', requestId: 'req_13bd9e', ip: '10.0.12.9', result: 'SUCCESS' },
    { id: 'a_9006', at: at(-1, '18:02'), actor: 'security_wang', role: 'SECURITY_AUDITOR', action: 'EXPORT_CREATE', resource: 'user:u_1025', userId: 'u_1025', user: '李同学', requestId: 'req_8c20aa', ip: '10.0.12.11', result: 'SUCCESS' },
    { id: 'a_9007', at: at(-1, '16:40'), actor: 'ops_chen', role: 'OPS_ADMIN', action: 'PARSE_RETRY', resource: 'parse:p_8803', userId: 'u_1027', user: '赵同学', requestId: 'req_6d11f4', ip: '10.0.12.8', result: 'SUCCESS' },
    { id: 'a_9008', at: at(-2, '12:10'), actor: 'ops_li', role: 'OPS_VIEWER', action: 'USER_DISABLE', resource: 'user:u_1030', userId: 'u_1030', user: '郑同学', requestId: 'req_0b39c2', ip: '10.0.12.9', result: 'DENIED' },
    { id: 'a_9009', at: at(-2, '11:05'), actor: 'ops_chen', role: 'OPS_ADMIN', action: 'SETTINGS_UPDATE', resource: 'settings:model', userId: null, user: '—', requestId: 'req_5f90d3', ip: '10.0.12.8', result: 'SUCCESS' },
    { id: 'a_9010', at: at(-3, '09:32'), actor: 'security_wang', role: 'SECURITY_AUDITOR', action: 'DELETE_APPROVE', resource: 'user:u_1034', userId: 'u_1034', user: '胡同学', requestId: 'req_77e1b5', ip: '10.0.12.11', result: 'SUCCESS' },
    { id: 'a_9011', at: at(-3, '08:50'), actor: 'ops_li', role: 'OPS_VIEWER', action: 'EXPORT_CREATE', resource: 'user:u_1032', userId: 'u_1032', user: '马同学', requestId: 'req_31ad88', ip: '10.0.12.9', result: 'FAILED' },
    { id: 'a_9012', at: at(-4, '19:20'), actor: 'ops_chen', role: 'OPS_ADMIN', action: 'RULE_ROLLBACK', resource: 'rule:r_11', userId: null, user: '—', requestId: 'req_90bc47', ip: '10.0.12.8', result: 'SUCCESS' }
  ];

  const exports = [
    { id: 'e_501', userId: 'u_1025', user: '李同学', format: 'JSON', status: 'DONE', requestedAt: at(-1, '18:02'), expiresAt: at(6, '18:02'), size: '2.4 MB' },
    { id: 'e_502', userId: 'u_1032', user: '马同学', format: 'CSV', status: 'FAILED', requestedAt: at(-3, '08:50'), expiresAt: at(4, '08:50'), size: '—' },
    { id: 'e_503', userId: 'u_1024', user: '陈同学', format: 'JSON', status: 'RUNNING', requestedAt: at(0, '09:35'), expiresAt: at(7, '09:35'), size: '—' },
    { id: 'e_504', userId: 'u_1027', user: '赵同学', format: 'JSON', status: 'EXPIRED', requestedAt: at(-12, '14:20'), expiresAt: at(-5, '14:20'), size: '3.1 MB' },
    { id: 'e_505', userId: null, user: null, format: 'CSV', status: 'EXPIRED', requestedAt: at(-25, '10:00'), expiresAt: at(-18, '10:00'), size: '1.8 MB' }
  ];

  const deletions = [
    { id: 'd_301', userId: 'u_1026', user: '王同学', status: 'COOLING', requestedAt: at(-2, '20:31'), purgeAt: at(5, '20:31'), reason: '用户主动申请' },
    { id: 'd_302', userId: 'u_1031', user: '孙同学', status: 'COOLING', requestedAt: at(-3, '09:12'), purgeAt: at(4, '09:12'), reason: '用户主动申请' },
    { id: 'd_303', userId: null, user: null, status: 'PURGED', requestedAt: at(-30, '12:00'), purgeAt: at(-23, '12:00'), reason: '冷静期结束' },
    { id: 'd_304', userId: 'u_1030', user: '郑同学', status: 'CANCELED', requestedAt: at(-9, '16:40'), purgeAt: at(-2, '16:40'), reason: '用户撤销' },
    { id: 'd_305', userId: 'u_1033', user: '朱同学', status: 'COOLING', requestedAt: at(-8, '15:00'), purgeAt: at(-1, '15:00'), reason: '用户主动申请 · 冷静期已结束' }
  ];

  const seeded = {
    version: STORE_VERSION,
    loggedIn: true,
    admin: { name: 'ops_chen', label: '运营管理员', role: 'OPS_ADMIN' },
    metrics: {
      totalUsers: 1284, activeToday: 326, newToday: 18, parseTotal: 1842,
      parseSuccess: 0.942, p95Latency: 8.4, modelCost: 128.4, pendingRequests: 5,
      parseTrend: [620, 710, 680, 840, 920, 880, 760],
      successTrend: [92, 93, 91, 95, 94, 96, 94],
      costTrend: [98, 104, 112, 118, 125, 131, 128],
      errorDist: [
        { label: '模型超时', count: 32 },
        { label: 'JSON 非法', count: 18 },
        { label: '低置信度', count: 14 },
        { label: '限流', count: 9 }
      ]
    },
    alerts: [
      { level: 'bad', title: '解析失败率 5.8% 超过阈值 5%', detail: '最近 24 小时失败 107 次，主要集中在外部模型超时。', view: 'parses' },
      { level: 'warn', title: '3 个删除工单将在 24 小时内到期', detail: '冷静期结束后需要人工确认清理，不能提前。', view: 'requests' },
      { level: 'info', title: '模型日预算已使用 64%', detail: '¥128.40 / ¥200.00；超过 90% 会自动切换规则模式。', view: 'settings' }
    ],
    users,
    parses,
    matches,
    rules,
    audit,
    exports,
    deletions,
    settings: {
      flags: { externalParse: true, wechatPush: true, autoRetry: true, purgeJob: true, manualReview: true },
      model: { provider: '外部模型 A', region: 'cn-east-1', dailyBudget: 200, timeout: 120, fallback: 'RULE' },
      retention: { auditDays: 730, analyzerDays: 30, backupDays: 30 },
      reviewThreshold: 0.8,
      admins: [
        { name: 'ops_chen', role: 'OPS_ADMIN', lastLogin: at(0, '09:38'), status: 'ACTIVE' },
        { name: 'ops_li', role: 'OPS_VIEWER', lastLogin: at(-1, '17:30'), status: 'ACTIVE' },
        { name: 'security_wang', role: 'SECURITY_AUDITOR', lastLogin: at(-3, '10:12'), status: 'ACTIVE' }
      ]
    }
  };
  return normalizeRequestData(normalizeMatchScores(seeded));
}

let state = loadState();
let route = { view: 'overview', param: null };
const filters = {
  users: { q: '', status: 'ALL', consent: 'ALL', page: 0 },
  parses: { q: '', status: 'ALL', engine: 'ALL', page: 0 },
  matches: { q: '', review: 'ALL', minScore: '', page: 0 },
  audit: { q: '', action: 'ALL', result: 'ALL', page: 0 },
  requests: { tab: 'exports', page: 0 },
  rules: { tab: 'job_family' }
};
let drawerKey = null;

function loadState() {
  try {
    const raw = localStorage.getItem(STORE_KEY);
    if (raw) {
      const parsed = JSON.parse(raw);
      if (parsed && parsed.version === STORE_VERSION && Array.isArray(parsed.users)) {
        return normalizeRequestData(normalizeMatchScores(parsed));
      }
    }
  } catch (error) {
    console.warn('admin state load failed', error);
  }
  const seeded = seedState();
  try { localStorage.setItem(STORE_KEY, JSON.stringify(seeded)); } catch (error) {}
  return seeded;
}
function save() {
  try { localStorage.setItem(STORE_KEY, JSON.stringify(state)); } catch (error) {}
}
function userById(id) { return state.users.find(user => user.id === id) || null; }
function parseById(id) { return state.parses.find(item => item.id === id) || null; }
function matchById(id) { return state.matches.find(item => item.id === id) || null; }
function ruleById(id) { return state.rules.find(item => item.id === id) || null; }
function exportById(id) { return state.exports.find(item => item.id === id) || null; }
function deletionById(id) { return state.deletions.find(item => item.id === id) || null; }
function addAudit(action, resource, userId, result = 'SUCCESS') {
  const user = userId ? userById(userId) : null;
  state.audit.unshift({
    id: uid('a'), at: `${todayISO()} ${nowTime()}`, actor: state.admin.name, role: state.admin.role,
    action, resource, userId: userId || null, user: user ? user.name : '—',
    requestId: `req_${Math.random().toString(36).slice(2, 8)}`, ip: '10.0.12.8', result
  });
}

function showToast(message) {
  const el = $('#toast');
  el.textContent = message;
  el.classList.add('show');
  clearTimeout(showToast.timer);
  showToast.timer = setTimeout(() => el.classList.remove('show'), 2200);
}
function openModal(html) {
  $('#modal').innerHTML = html;
  $('#modal-layer').classList.add('open');
}
function closeModal() { $('#modal-layer').classList.remove('open'); }
function openDrawer(key, html) {
  drawerKey = key;
  $('#drawer').innerHTML = html;
  const layer = $('#drawer-layer');
  layer.classList.add('open');
  layer.setAttribute('aria-hidden', 'false');
}
function closeDrawer() {
  const layer = $('#drawer-layer');
  layer.classList.remove('open');
  layer.setAttribute('aria-hidden', 'true');
  drawerKey = null;
}
function downloadFile(name, content, type) {
  const blob = new Blob([content], { type });
  const url = URL.createObjectURL(blob);
  const anchor = document.createElement('a');
  anchor.href = url;
  anchor.download = name;
  document.body.appendChild(anchor);
  anchor.click();
  anchor.remove();
  setTimeout(() => URL.revokeObjectURL(url), 1500);
}

function statusPill(label, cls) {
  return `<span class="pill ${cls || 'neutral'}">${esc(label)}</span>`;
}
function userStatusPill(status) {
  return statusPill(USER_STATUS[status] || status, USER_STATUS_CLASS[status]);
}
function parseStatusPill(status) {
  return statusPill(PARSE_STATUS[status] || status, PARSE_STATUS_CLASS[status]);
}
function reviewPill(status) {
  return statusPill(REVIEW_STATUS[status] || status, REVIEW_STATUS_CLASS[status]);
}
function rulePill(status) {
  return statusPill(RULE_STATUS[status] || status, RULE_STATUS_CLASS[status]);
}
function requestPill(status) {
  return statusPill(REQUEST_STATUS[status] || status, REQUEST_STATUS_CLASS[status]);
}
function resultPill(result) {
  return statusPill(result === 'SUCCESS' ? '成功' : result === 'DENIED' ? '拒绝' : '失败', RESULT_CLASS[result]);
}

function parseRoute() {
  const raw = (location.hash || '#/overview').replace(/^#\/?/, '');
  const [view, param] = raw.split('/');
  const allowed = new Set(['overview', 'users', 'parses', 'matches', 'rules', 'audit', 'requests', 'settings']);
  route = { view: allowed.has(view) ? view : 'overview', param: param || null };
}
function navigate(view, param) {
  const hash = '#/' + view + (param ? '/' + param : '');
  if (location.hash === hash) { parseRoute(); render(); }
  else location.hash = hash;
}
function render() {
  if (!state.loggedIn) { renderLogin(); return; }
  $('#login-root').hidden = true;
  $('#admin-root').hidden = false;
  renderSidebar();
  renderTopbar();
  renderView();
}
function renderSidebar() {
  const active = route.view;
  const badgeValue = badge => {
    if (badge === 'users') return state.users.length;
    if (badge === 'parses') return state.parses.filter(item => item.status === 'FAILED' || item.status === 'TIMEOUT').length;
    if (badge === 'matches') return state.matches.filter(item => item.review === 'PENDING').length;
    if (badge === 'requests') return state.deletions.filter(item => item.status === 'COOLING' || item.status === 'PURGE_QUEUED').length + state.exports.filter(item => item.status === 'FAILED').length;
    return '';
  };
  $('#sidebar').innerHTML = `
    <div class="brand"><div class="logo">O</div><div><b>OfferDesk Ops</b><small>运营管理后台</small></div></div>
    <div class="env-pill">生产环境 · 演示数据</div>
    ${NAV.map(group => `
      <div class="nav-label">${group.group}</div>
      ${group.items.map(item => `<button class="nav-item ${active === item.view ? 'active' : ''}" data-action="navigate" data-view="${item.view}">
        <span class="ico">${item.icon}</span><span>${item.label}</span>
        ${item.badge ? `<span class="badge">${badgeValue(item.badge)}</span>` : ''}
      </button>`).join('')}
    `).join('')}
    <div class="sidebar-foot">
      <div class="admin-card"><div class="avatar">${esc(state.admin.label.slice(0, 1))}</div><div><b>${esc(state.admin.name)}</b><small>${esc(state.admin.label)}</small></div></div>
      <button class="logout-link" data-action="open-logout">退出登录</button>
    </div>`;
}
function renderTopbar() {
  const meta = VIEW_META[route.view] || VIEW_META.overview;
  const now = new Date();
  const dateLabel = `${now.getMonth() + 1} 月 ${now.getDate()} 日`;
  $('#topbar').innerHTML = `
    <div class="top-left">
      <div>
        <div class="crumb">${esc(meta.crumb)}</div>
        <div class="top-title">${esc(meta.title)}</div>
      </div>
    </div>
    <div class="top-right">
      <span class="env-tag">生产环境</span>
      <span class="tiny muted">数据截止 ${dateLabel} ${nowTime()}</span>
      <button class="icon-btn" data-action="refresh" title="刷新">↻</button>
      <div class="top-user"><div class="avatar">${esc(state.admin.label.slice(0, 1))}</div><div><b>${esc(state.admin.name)}</b><small>${esc(state.admin.label)}</small></div></div>
    </div>`;
}
function renderLogin() {
  $('#admin-root').hidden = true;
  const root = $('#login-root');
  root.hidden = false;
  root.innerHTML = `
    <div class="login-card">
      <div class="brand" style="padding:0"><div class="logo">O</div><div><b>OfferDesk Ops</b><small style="color:var(--muted)">运营管理后台</small></div></div>
      <h1>运营管理后台</h1>
      <p>仅运营与安全角色可进入。管理端只展示脱敏账号、任务元数据和审计记录，不展示用户简历或 JD 全文。</p>
      <div class="notice">演示环境：数据为 mock，操作只写入本机 localStorage，不会影响真实用户。</div>
      <div class="login-foot"><button class="btn lime" style="width:100%" data-action="login">进入演示后台</button></div>
      <div class="login-meta"><span>角色：运营管理员</span><span>OPS_ADMIN</span></div>
      <p class="login-note">真实上线需要独立的 admin 角色、RBAC、二次认证和审计告警。</p>
    </div>`;
}
function renderView() {
  switch (route.view) {
    case 'overview': renderOverview(); break;
    case 'users': renderUsers(); break;
    case 'parses': renderParses(); break;
    case 'matches': renderMatches(); break;
    case 'rules': renderRules(); break;
    case 'audit': renderAudit(); break;
    case 'requests': renderRequests(); break;
    case 'settings': renderSettings(); break;
    default: renderOverview();
  }
}
function setContent(html) {
  $('#content').innerHTML = html;
}
function pageSlice(rows, page) {
  const total = rows.length;
  const maxPage = Math.max(0, Math.ceil(total / PAGE_SIZE) - 1);
  const current = Math.min(page, maxPage);
  return {
    rows: rows.slice(current * PAGE_SIZE, current * PAGE_SIZE + PAGE_SIZE),
    total, maxPage, current,
    start: total ? current * PAGE_SIZE + 1 : 0,
    end: Math.min(current * PAGE_SIZE + PAGE_SIZE, total)
  };
}
function pagerHTML(scope, data) {
  return `<div class="pager"><span>显示 ${data.start}–${data.end} / 共 ${data.total} 条</span>
    <span class="row">
      <button class="btn small secondary" data-action="page" data-scope="${scope}" data-page="${data.current - 1}" ${data.current <= 0 ? 'disabled' : ''}>上一页</button>
      <button class="btn small secondary" data-action="page" data-scope="${scope}" data-page="${data.current + 1}" ${data.current >= data.maxPage ? 'disabled' : ''}>下一页</button>
    </span></div>`;
}

/* ============================================================
   Views
   ============================================================ */

function barsHTML(values, labels, cls) {
  const max = Math.max(1, ...values);
  return `<div class="bar-chart">${values.map((value, index) => `<div class="bar-col"><b>${value}</b><i class="${cls || ''}" style="height:${Math.max(4, value / max * 100)}%"></i><span>${labels[index]}</span></div>`).join('')}</div>`;
}
function searchHTML(scope, placeholder) {
  return `<div class="search"><span class="muted">⌕</span><input data-search="${scope}" value="${esc(filters[scope].q)}" placeholder="${esc(placeholder)}"></div>`;
}
function selectHTML(scope, key, options, value) {
  return `<select class="select" data-filter="${key}" data-scope="${scope}">${options.map(([keyValue, label]) => `<option value="${keyValue}" ${value === keyValue ? 'selected' : ''}>${label}</option>`).join('')}</select>`;
}

function renderOverview() {
  const m = state.metrics;
  const dates = Array.from({ length: 7 }, (_, index) => addDaysISO(index - 6).slice(5));
  const recent = state.audit.slice(0, 6);
  setContent(`
    <div class="kpi-grid">
      <div class="kpi"><div class="label">今日活跃用户</div><div class="value">${m.activeToday}</div><div class="delta up">较昨日 +4.2%</div></div>
      <div class="kpi"><div class="label">今日新增用户</div><div class="value">${m.newToday}</div><div class="delta">目标 30 / 日</div></div>
      <div class="kpi"><div class="label">解析成功率</div><div class="value">${(m.parseSuccess * 100).toFixed(1)}<small>%</small></div><div class="delta bad">失败率 5.8% · 超阈值</div></div>
      <div class="kpi"><div class="label">P95 解析耗时</div><div class="value">${m.p95Latency}<small>s</small></div><div class="delta">目标 ≤ 12s</div></div>
      <div class="kpi"><div class="label">今日模型成本</div><div class="value">¥${m.modelCost.toFixed(2)}</div><div class="delta warn">预算使用 64%</div></div>
      <div class="kpi"><div class="label">待处理工单</div><div class="value">${m.pendingRequests}</div><div class="delta warn">3 个删除即将到期</div></div>
    </div>
    <div class="dash-grid">
      <div class="chart-card">
        <div class="chart-head"><div><h3>近 7 天解析量</h3><div class="sub">蓝色为请求量，成功率为 LLM 解析结果</div></div><span class="pill blue">${m.parseTotal} 累计</span></div>
        ${barsHTML(m.parseTrend, dates, 'lime')}
        <div class="mini-row" style="margin-top:8px"><span class="muted">成功率趋势</span><b>${m.successTrend.map(value => value + '%').join(' · ')}</b></div>
      </div>
      <div class="chart-card">
        <div class="chart-head"><div><h3>系统告警</h3><div class="sub">按严重程度排序</div></div><span class="pill red">${state.alerts.filter(item => item.level === 'bad').length} 严重</span></div>
        <div class="alert-list">
          ${state.alerts.map(alert => `<div class="alert ${alert.level}"><span class="dot"></span><div style="flex:1"><b>${esc(alert.title)}</b><small>${esc(alert.detail)}</small></div><button class="btn link" data-action="navigate" data-view="${alert.view}">查看</button></div>`).join('')}
        </div>
      </div>
      <div class="chart-card">
        <div class="chart-head"><div><h3>错误分布</h3><div class="sub">最近 24 小时失败原因</div></div><span class="pill orange">107 次</span></div>
        <div style="margin-top:12px">
          ${state.metrics.errorDist.map(item => {
            const max = Math.max(...state.metrics.errorDist.map(error => error.count), 1);
            return `<div class="mini-row"><span>${esc(item.label)}</span><div style="flex:1;margin:0 10px;height:7px;background:var(--line-2);border-radius:4px;overflow:hidden"><i style="display:block;height:100%;width:${item.count / max * 100}%;background:var(--orange);border-radius:4px"></i></div><b>${item.count}</b></div>`;
          }).join('')}
        </div>
        <div class="danger-box" style="margin-top:12px;padding:10px 12px">
          <div class="between"><span class="tiny"><b style="color:var(--red)">外部模型超时</b> 占失败原因 30%</span><button class="btn small secondary" data-action="navigate" data-view="settings">检查降级</button></div>
        </div>
      </div>
      <div class="chart-card">
        <div class="chart-head"><div><h3>模型成本趋势</h3><div class="sub">近 7 天，单位 ¥</div></div><span class="pill neutral">预算 ¥200 / 日</span></div>
        ${barsHTML(state.metrics.costTrend, dates, '')}
        <div class="mini-row" style="margin-top:8px"><span class="muted">今日已用</span><b>¥${state.metrics.modelCost.toFixed(2)} / ¥${state.settings.model.dailyBudget.toFixed(2)}</b></div>
      </div>
    </div>
    <div class="section-head"><b>最近管理员操作</b><button class="btn small secondary" data-action="navigate" data-view="audit">查看全部</button></div>
    <div class="table-card">
      <table class="table">
        <thead><tr><th>时间</th><th>操作者</th><th>动作</th><th>资源</th><th>结果</th><th>request_id</th></tr></thead>
        <tbody>${recent.map(item => `<tr><td class="mono">${fmtDateTime(item.at)}</td><td>${esc(item.actor)}</td><td>${esc(ACTION_LABEL[item.action] || item.action)}</td><td class="mono">${esc(item.resource)}</td><td>${resultPill(item.result)}</td><td class="mono">${esc(item.requestId)}</td></tr>`).join('')}</tbody>
      </table>
    </div>`);
}

function renderUsers() {
  const filter = filters.users;
  let rows = state.users.slice();
  if (filter.q) rows = rows.filter(user => `${user.name} ${user.id} ${user.openid} ${user.note}`.toLowerCase().includes(filter.q.toLowerCase()));
  if (filter.status !== 'ALL') rows = rows.filter(user => user.status === filter.status);
  if (filter.consent !== 'ALL') rows = rows.filter(user => filter.consent === 'EXTERNAL' ? user.externalParse : user.wechat);
  const pageData = pageSlice(rows, filter.page);
  const active = state.users.filter(user => user.status === 'ACTIVE').length;
  const pending = state.users.filter(user => user.status === 'PENDING_DELETE').length;
  const disabled = state.users.filter(user => user.status === 'DISABLED').length;
  setContent(`
    <div class="kpi-grid four">
      <div class="kpi"><div class="label">总用户</div><div class="value">${state.metrics.totalUsers.toLocaleString()}</div><div class="delta">演示样本 ${state.users.length} 条</div></div>
      <div class="kpi"><div class="label">正常账号</div><div class="value">${active}</div><div class="delta up">样本内正常</div></div>
      <div class="kpi"><div class="label">待删除</div><div class="value">${pending}</div><div class="delta warn">冷静期结束后清理</div></div>
      <div class="kpi"><div class="label">已禁用</div><div class="value">${disabled}</div><div class="delta bad">异常登录 / 风控</div></div>
    </div>
    <div class="filters" style="margin-top:12px">
      ${searchHTML('users', '搜用户、ID 或 openid')}
      ${selectHTML('users', 'status', [['ALL', '全部状态'], ['ACTIVE', '正常'], ['DISABLED', '已禁用'], ['PENDING_DELETE', '待删除'], ['DELETED', '已删除']], filter.status)}
      ${selectHTML('users', 'consent', [['ALL', '全部授权'], ['EXTERNAL', '已开外部解析'], ['WECHAT', '已开微信通知']], filter.consent)}
      <button class="btn secondary" data-action="export-users">导出用户列表</button>
    </div>
    <div class="table-card">
      <table class="table">
        <thead><tr><th>用户</th><th>状态</th><th>注册</th><th>最近活跃</th><th>岗位 / 投递</th><th>外部解析</th><th>微信通知</th><th style="text-align:right">操作</th></tr></thead>
        <tbody>${pageData.rows.map(user => `<tr>
          <td><div class="co"><span class="avatar" style="width:26px;height:26px;border-radius:6px;font-size:10px">${esc(user.name.slice(0, 1))}</span><span><b>${esc(user.name)}</b><small>${esc(user.id)} · ${esc(user.openid)}</small></span></div></td>
          <td>${userStatusPill(user.status)}</td>
          <td class="mono">${fmtDate(user.createdAt)}</td>
          <td class="mono">${fmtDateTime(user.lastActiveAt)}</td>
          <td class="num">${user.jobs} / ${user.apps}</td>
          <td>${user.externalParse ? statusPill('已开启', 'green') : statusPill('未开启', 'neutral')}</td>
          <td>${user.wechat ? statusPill('已开启', 'green') : statusPill('未开启', 'neutral')}</td>
          <td><div class="row" style="justify-content:flex-end;gap:6px;flex-wrap:nowrap">
            <button class="btn link" data-action="open-user" data-id="${user.id}">查看</button>
            ${user.status === 'ACTIVE' ? `<button class="btn link" data-action="disable-user" data-id="${user.id}" style="color:var(--red)">禁用</button>` : user.status === 'DISABLED' ? `<button class="btn link" data-action="enable-user" data-id="${user.id}">启用</button>` : ''}
            <button class="btn link" data-action="export-user" data-id="${user.id}">导出</button>
            ${user.status !== 'PENDING_DELETE' && user.status !== 'DELETED' ? `<button class="btn link" data-action="delete-user" data-id="${user.id}" style="color:var(--red)">删除</button>` : ''}
          </div></td>
        </tr>`).join('') || '<tr><td colspan="8"><div class="empty"><h3>没有匹配的用户</h3><p>换个筛选条件试试。</p></div></td></tr>'}</tbody>
      </table>
      ${pagerHTML('users', pageData)}
    </div>
    <div class="helper" style="margin-top:10px">管理端不展示用户简历、JD 全文或外部模型原始请求；导出与删除均以工单形式处理。</div>`);
}

function renderParses() {
  const filter = filters.parses;
  let rows = state.parses.slice();
  if (filter.q) rows = rows.filter(item => `${item.id} ${item.user} ${item.job} ${item.error}`.toLowerCase().includes(filter.q.toLowerCase()));
  if (filter.status !== 'ALL') rows = rows.filter(item => item.status === filter.status);
  if (filter.engine !== 'ALL') rows = rows.filter(item => item.engine === filter.engine);
  const pageData = pageSlice(rows, filter.page);
  const failed = state.parses.filter(item => item.status === 'FAILED' || item.status === 'TIMEOUT').length;
  const avgLatency = state.parses.reduce((sum, item) => sum + item.latency, 0) / Math.max(1, state.parses.length) / 1000;
  const avgCost = state.parses.reduce((sum, item) => sum + item.cost, 0) / Math.max(1, state.parses.length);
  setContent(`
    <div class="kpi-grid four">
      <div class="kpi"><div class="label">解析任务</div><div class="value">${state.metrics.parseTotal.toLocaleString()}</div><div class="delta">演示样本 ${state.parses.length} 条</div></div>
      <div class="kpi"><div class="label">成功率</div><div class="value">${(state.metrics.parseSuccess * 100).toFixed(1)}<small>%</small></div><div class="delta bad">失败 / 超时 ${failed} 条</div></div>
      <div class="kpi"><div class="label">平均耗时</div><div class="value">${avgLatency.toFixed(1)}<small>s</small></div><div class="delta">P95 ${state.metrics.p95Latency}s</div></div>
      <div class="kpi"><div class="label">平均成本</div><div class="value">¥${avgCost.toFixed(2)}</div><div class="delta">仅 LLM 任务计费</div></div>
    </div>
    <div class="filters" style="margin-top:12px">
      ${searchHTML('parses', '搜任务、用户、岗位或错误')}
      ${selectHTML('parses', 'status', [['ALL', '全部状态'], ['DONE', '成功'], ['FAILED', '失败'], ['TIMEOUT', '超时'], ['RUNNING', '进行中']], filter.status)}
      ${selectHTML('parses', 'engine', [['ALL', '全部引擎'], ['LLM', 'LLM'], ['RULE', '规则模式']], filter.engine)}
    </div>
    <div class="table-card">
      <table class="table">
        <thead><tr><th>任务</th><th>用户</th><th>岗位</th><th>引擎</th><th>状态</th><th>置信度</th><th>耗时</th><th>成本</th><th>重试</th><th>时间</th><th style="text-align:right">操作</th></tr></thead>
        <tbody>${pageData.rows.map(item => `<tr>
          <td class="mono">${esc(item.id)}</td>
          <td>${esc(item.user)}</td>
          <td class="strong">${esc(item.job)}</td>
          <td><span class="tag">${esc(item.engine)}</span></td>
          <td>${parseStatusPill(item.status)}</td>
          <td class="num">${Math.round(item.confidence * 100)}%</td>
          <td class="num mono">${(item.latency / 1000).toFixed(1)}s</td>
          <td class="num mono">${item.cost ? '¥' + item.cost.toFixed(2) : '—'}</td>
          <td class="num">${item.retries}</td>
          <td class="mono">${fmtDateTime(item.createdAt)}</td>
          <td><div class="row" style="justify-content:flex-end;gap:6px;flex-wrap:nowrap">
            <button class="btn link" data-action="open-parse" data-id="${item.id}">查看</button>
            ${item.status === 'FAILED' || item.status === 'TIMEOUT' ? `<button class="btn link" data-action="retry-parse" data-id="${item.id}">重试</button>` : ''}
            ${item.engine === 'LLM' ? `<button class="btn link" data-action="rule-parse" data-id="${item.id}" style="color:var(--muted)">规则</button>` : ''}
          </div></td>
        </tr>`).join('') || '<tr><td colspan="11"><div class="empty"><h3>没有匹配的任务</h3><p>换个筛选条件试试。</p></div></td></tr>'}</tbody>
      </table>
      ${pagerHTML('parses', pageData)}
    </div>
    <div class="notice" style="margin-top:10px">解析详情只展示脱敏摘要和元数据，不展示 JD 全文；重试不重复计费，规则模式不调用外部模型。</div>`);
}

function renderMatches() {
  const filter = filters.matches;
  let rows = state.matches.slice();
  if (filter.q) rows = rows.filter(item => `${item.id} ${item.user} ${item.job}`.toLowerCase().includes(filter.q.toLowerCase()));
  if (filter.review !== 'ALL') rows = rows.filter(item => item.review === filter.review);
  if (filter.minScore) rows = rows.filter(item => item.score >= Number(filter.minScore));
  const pageData = pageSlice(rows, filter.page);
  const avg = state.matches.reduce((sum, item) => sum + item.score, 0) / Math.max(1, state.matches.length);
  const pending = state.matches.filter(item => item.review === 'PENDING').length;
  const flagged = state.matches.filter(item => item.review === 'FLAGGED').length;
  setContent(`
    <div class="kpi-grid four">
      <div class="kpi"><div class="label">匹配报告</div><div class="value">${state.matches.length ? '1,506' : '0'}</div><div class="delta">演示样本 ${state.matches.length} 条</div></div>
      <div class="kpi"><div class="label">平均匹配分</div><div class="value">${avg.toFixed(1)}</div><div class="delta">按 70/30 规则</div></div>
      <div class="kpi"><div class="label">待复核</div><div class="value">${pending}</div><div class="delta warn">低置信度优先</div></div>
      <div class="kpi"><div class="label">已标记</div><div class="value">${flagged}</div><div class="delta bad">证据不足 / 分数异常</div></div>
    </div>
    <div class="filters" style="margin-top:12px">
      ${searchHTML('matches', '搜报告、用户或岗位')}
      ${selectHTML('matches', 'review', [['ALL', '全部复核状态'], ['PENDING', '待复核'], ['REVIEWED', '已复核'], ['FLAGGED', '已标记']], filter.review)}
      <select class="select" data-filter="minScore" data-scope="matches">
        <option value="">全部分数</option>
        ${[60, 70, 75, 80].map(score => `<option value="${score}" ${filter.minScore === String(score) ? 'selected' : ''}>≥ ${score}</option>`).join('')}
      </select>
    </div>
    <div class="table-card">
      <table class="table">
        <thead><tr><th>报告</th><th>用户</th><th>岗位</th><th>匹配分</th><th>覆盖</th><th>门槛</th><th>证据</th><th>复核</th><th>时间</th><th style="text-align:right">操作</th></tr></thead>
        <tbody>${pageData.rows.map(item => `<tr>
          <td class="mono">${esc(item.id)}</td>
          <td>${esc(item.user)}</td>
          <td class="strong">${esc(item.job)}</td>
          <td class="num strong">${item.score}</td>
          <td class="num">${Math.round(item.coverage * 100)}%</td>
          <td class="num">${Math.round(item.gate * 100)}%</td>
          <td class="num">${item.evidence} 条</td>
          <td>${reviewPill(item.review)}</td>
          <td class="mono">${fmtDateTime(item.createdAt)}</td>
          <td><div class="row" style="justify-content:flex-end;gap:6px;flex-wrap:nowrap">
            <button class="btn link" data-action="open-match" data-id="${item.id}">查看</button>
            ${item.review !== 'REVIEWED' ? `<button class="btn link" data-action="review-match" data-id="${item.id}">复核</button>` : ''}
            ${item.review !== 'FLAGGED' ? `<button class="btn link" data-action="flag-match" data-id="${item.id}" style="color:var(--red)">标记</button>` : ''}
          </div></td>
        </tr>`).join('') || '<tr><td colspan="10"><div class="empty"><h3>没有匹配的报告</h3><p>换个筛选条件试试。</p></div></td></tr>'}</tbody>
      </table>
      ${pagerHTML('matches', pageData)}
    </div>
    <div class="helper" style="margin-top:10px">匹配质量页只展示分数、覆盖、门槛和证据条数；不展示简历条目原文，避免管理员越权查看用户材料。</div>`);
}

function renderRules() {
  const tab = filters.rules.tab;
  const rows = state.rules.filter(item => item.type === tab).sort((a, b) => String(b.updatedAt).localeCompare(String(a.updatedAt)));
  setContent(`
    <div class="between" style="margin-bottom:10px">
      <div class="tabs" style="margin:0;border:0">
        <button class="tab ${tab === 'job_family' ? 'active' : ''}" data-action="set-rule-tab" data-tab="job_family">岗位族规则</button>
        <button class="tab ${tab === 'skill_alias' ? 'active' : ''}" data-action="set-rule-tab" data-tab="skill_alias">技能别名</button>
      </div>
      <button class="btn" data-action="new-rule-version">＋ 新建版本</button>
    </div>
    <div class="table-card">
      <table class="table">
        <thead><tr><th>版本</th><th>名称</th><th>规则数</th><th>状态</th><th>更新人</th><th>更新时间</th><th style="text-align:right">操作</th></tr></thead>
        <tbody>${rows.map(item => `<tr>
          <td class="mono strong">${esc(item.version)}</td>
          <td>${esc(item.name)}</td>
          <td class="num">${item.count}</td>
          <td>${rulePill(item.status)}</td>
          <td>${esc(item.updatedBy)}</td>
          <td class="mono">${fmtDateTime(item.updatedAt)}</td>
          <td><div class="row" style="justify-content:flex-end;gap:6px;flex-wrap:nowrap">
            <button class="btn link" data-action="diff-rule" data-id="${item.id}">查看 diff</button>
            ${item.status === 'DRAFT' ? `<button class="btn link" data-action="publish-rule" data-id="${item.id}">发布</button>` : ''}
            ${item.status === 'ARCHIVED' ? `<button class="btn link" data-action="rollback-rule" data-id="${item.id}" style="color:var(--orange)">回滚</button>` : ''}
          </div></td>
        </tr>`).join('') || '<tr><td colspan="7"><div class="empty"><h3>还没有规则版本</h3><p>新建一个版本开始。</p></div></td></tr>'}</tbody>
      </table>
    </div>
    <div class="notice" style="margin-top:10px">规则发布只影响之后的解析与分类，不回溯修改历史报告；回滚会创建一个新的发布版本并保留旧版本。</div>`);
}

function renderAudit() {
  const filter = filters.audit;
  let rows = state.audit.slice();
  if (filter.q) rows = rows.filter(item => `${item.actor} ${item.resource} ${item.user} ${item.requestId}`.toLowerCase().includes(filter.q.toLowerCase()));
  if (filter.action !== 'ALL') rows = rows.filter(item => item.action === filter.action);
  if (filter.result !== 'ALL') rows = rows.filter(item => item.result === filter.result);
  const pageData = pageSlice(rows, filter.page);
  setContent(`
    <div class="filters">
      ${searchHTML('audit', '搜操作者、资源、request_id')}
      ${selectHTML('audit', 'action', [['ALL', '全部动作'], ...Object.entries(ACTION_LABEL)], filter.action)}
      ${selectHTML('audit', 'result', [['ALL', '全部结果'], ['SUCCESS', '成功'], ['DENIED', '拒绝'], ['FAILED', '失败']], filter.result)}
      <button class="btn secondary" data-action="export-audit">导出 CSV</button>
    </div>
    <div class="table-card">
      <table class="table">
        <thead><tr><th>时间</th><th>操作者</th><th>角色</th><th>动作</th><th>资源</th><th>用户</th><th>request_id</th><th>IP</th><th>结果</th><th style="text-align:right">操作</th></tr></thead>
        <tbody>${pageData.rows.map(item => `<tr>
          <td class="mono">${fmtDateTime(item.at)}</td>
          <td class="strong">${esc(item.actor)}</td>
          <td><span class="tag">${esc(item.role)}</span></td>
          <td>${esc(ACTION_LABEL[item.action] || item.action)}</td>
          <td class="mono">${esc(item.resource)}</td>
          <td>${esc(item.user)}</td>
          <td class="mono">${esc(item.requestId)}</td>
          <td class="mono">${esc(item.ip)}</td>
          <td>${resultPill(item.result)}</td>
          <td><div class="row" style="justify-content:flex-end"><button class="btn link" data-action="open-audit" data-id="${item.id}">详情</button></div></td>
        </tr>`).join('') || '<tr><td colspan="10"><div class="empty"><h3>没有匹配的日志</h3><p>换个筛选条件试试。</p></div></td></tr>'}</tbody>
      </table>
      ${pagerHTML('audit', pageData)}
    </div>
    <div class="helper" style="margin-top:10px">审计日志保留 2 年；账号注销后匿名化保留；不记录简历、JD 或模型请求全文。</div>`);
}

function renderRequests() {
  const tab = filters.requests.tab;
  if (tab === 'exports') {
    const rows = state.exports.slice().sort((a, b) => String(b.requestedAt).localeCompare(String(a.requestedAt)));
    const pageData = pageSlice(rows, filters.requests.page);
    setContent(`
      <div class="tabs">
        <button class="tab active" data-action="set-request-tab" data-tab="exports">导出工单</button>
        <button class="tab" data-action="set-request-tab" data-tab="deletions">删除工单</button>
      </div>
      <div class="table-card">
        <table class="table">
          <thead><tr><th>工单</th><th>用户</th><th>格式</th><th>状态</th><th>申请时间</th><th>过期时间</th><th>大小</th><th style="text-align:right">操作</th></tr></thead>
          <tbody>${pageData.rows.map(item => `<tr>
            <td class="mono">${esc(item.id)}</td>
            <td>${esc(requestUserLabel(item))}</td>
            <td><span class="tag">${esc(item.format)}</span></td>
            <td>${requestPill(item.status)}</td>
            <td class="mono">${fmtDateTime(item.requestedAt)}</td>
            <td class="mono">${fmtDateTime(item.expiresAt)}</td>
            <td class="mono">${esc(item.size)}</td>
            <td><div class="row" style="justify-content:flex-end;gap:6px;flex-wrap:nowrap">
              <button class="btn link" data-action="open-request" data-id="${item.id}" data-kind="export">查看</button>
              ${item.status === 'FAILED' ? `<button class="btn link" data-action="retry-export" data-id="${item.id}">重试</button>` : ''}
              ${item.status === 'DONE' ? `<button class="btn link" data-action="deliver-export" data-id="${item.id}">标记已交付</button>` : ''}
            </div></td>
          </tr>`).join('') || '<tr><td colspan="8"><div class="empty"><h3>还没有导出工单</h3><p>用户申请导出后会出现在这里。</p></div></td></tr>'}</tbody>
        </table>
        ${pagerHTML('requests', pageData)}
      </div>
      <div class="helper" style="margin-top:10px">导出文件由系统生成，管理员只处理状态；下载链接默认 7 天后过期，过期后需重新申请。</div>`);
  } else {
    const rows = state.deletions.slice().sort((a, b) => String(b.requestedAt).localeCompare(String(a.requestedAt)));
    const pageData = pageSlice(rows, filters.requests.page);
    setContent(`
      <div class="tabs">
        <button class="tab" data-action="set-request-tab" data-tab="exports">导出工单</button>
        <button class="tab active" data-action="set-request-tab" data-tab="deletions">删除工单</button>
      </div>
      <div class="table-card">
        <table class="table">
          <thead><tr><th>工单</th><th>用户</th><th>状态</th><th>申请时间</th><th>冷静期结束</th><th>原因</th><th style="text-align:right">操作</th></tr></thead>
          <tbody>${pageData.rows.map(item => `<tr>
            <td class="mono">${esc(item.id)}</td>
            <td>${esc(requestUserLabel(item))}</td>
            <td>${requestPill(item.status)}</td>
            <td class="mono">${fmtDateTime(item.requestedAt)}</td>
            <td class="mono">${fmtDateTime(item.purgeAt)}</td>
            <td>${esc(item.reason)}</td>
            <td><div class="row" style="justify-content:flex-end;gap:6px;flex-wrap:nowrap">
              <button class="btn link" data-action="open-request" data-id="${item.id}" data-kind="deletion">查看</button>
              ${item.status === 'COOLING' ? `<button class="btn link" data-action="approve-delete" data-id="${item.id}">到期清理</button>` : ''}
            </div></td>
          </tr>`).join('') || '<tr><td colspan="7"><div class="empty"><h3>还没有删除工单</h3><p>用户申请删除后会出现在这里。</p></div></td></tr>'}</tbody>
        </table>
        ${pagerHTML('requests', pageData)}
      </div>
      <div class="notice" style="margin-top:10px">删除必须等 7 天冷静期结束；冷静期内用户可撤销。管理员只能看到状态和计数，不能查看简历全文。</div>`);
  }
}

function renderSettings() {
  const flags = state.settings.flags;
  const model = state.settings.model;
  const retention = state.settings.retention;
  const providerParts = String(model.provider || '外部模型 A').split('·').map(part => part.trim()).filter(Boolean);
  const providerName = providerParts[0] || '外部模型 A';
  const regionName = String(model.region || providerParts[1] || 'cn-east-1').trim();
  setContent(`
    <div class="settings-grid">
      <div class="settings-section">
        <div class="between"><b style="font-size:12px">功能开关</b><span class="pill neutral">即时生效</span></div>
        <div style="margin-top:8px">
          ${[
            ['externalParse', '外部模型解析', '关闭后所有解析切到规则模式，不发送 JD 原文'],
            ['wechatPush', '微信订阅消息', '关闭后只保留站内任务，不丢任务'],
            ['autoRetry', '失败自动重试', '最多重试 1 次，仍失败则降级并记录'],
            ['purgeJob', '注销清理任务', '冷静期结束后执行 purge_user'],
            ['manualReview', '低置信度人工复核', '平均置信度 < 0.8 进入复核队列']
          ].map(([key, title, desc]) => `<div class="settings-row"><div><b>${title}</b><small>${desc}</small></div><button class="switch ${flags[key] ? 'on' : ''}" data-action="toggle-flag" data-key="${key}" aria-label="${title}"></button></div>`).join('')}
        </div>
      </div>
      <div class="settings-section">
        <div class="between"><b style="font-size:12px">模型与降级</b><span class="pill blue">外部模型 A</span></div>
        <div class="field"><span>供应商</span><input class="input" id="setting-provider" value="${esc(providerName)}"></div>
        <div class="field"><span>区域</span><input class="input" id="setting-region" value="${esc(regionName)}"></div>
        <div class="field"><span>每日预算 · ¥</span><input class="input" id="setting-budget" type="number" value="${model.dailyBudget}"></div>
        <div class="field"><span>解析超时 · 秒</span><input class="input" id="setting-timeout" type="number" value="${model.timeout}"></div>
        <div class="field"><span>降级策略</span><select class="select" id="setting-fallback"><option value="RULE" ${model.fallback === 'RULE' ? 'selected' : ''}>超时 / 超预算切规则模式</option><option value="RETRY" ${model.fallback === 'RETRY' ? 'selected' : ''}>只重试一次</option></select></div>
      </div>
      <div class="settings-section">
        <div class="between"><b style="font-size:12px">数据保留</b><span class="pill neutral">合规</span></div>
        <div class="field"><span>审计日志 · 天</span><input class="input" id="setting-audit" type="number" value="${retention.auditDays}"></div>
        <div class="field"><span>分析日志 · 天</span><input class="input" id="setting-analyzer" type="number" value="${retention.analyzerDays}"></div>
        <div class="field"><span>备份保留 · 天</span><input class="input" id="setting-backup" type="number" value="${retention.backupDays}"></div>
        <div class="notice" style="margin-top:10px">账号注销后审计日志匿名化保留，分析日志直接删除。</div>
      </div>
      <div class="settings-section">
        <div class="between"><b style="font-size:12px">管理员与角色</b><span class="pill purple">RBAC</span></div>
        <div style="margin-top:8px">
          ${state.settings.admins.map(admin => `<div class="settings-row"><div><b>${esc(admin.name)}</b><small>${esc(admin.role)} · 最近登录 ${fmtDateTime(admin.lastLogin)}</small></div>${statusPill(admin.status === 'ACTIVE' ? '正常' : '禁用', admin.status === 'ACTIVE' ? 'green' : 'red')}</div>`).join('')}
        </div>
        <div class="helper" style="margin-top:10px">真实上线需要独立 admin 账号体系、二次认证和操作审计告警。</div>
      </div>
    </div>
    <div class="danger-box" style="margin-top:12px">
      <div class="between"><div><b style="font-size:12px">危险操作</b><div class="tiny muted" style="margin-top:3px">会影响全站，必须二次确认并写审计日志。</div></div><span class="pill red">仅 OPS_ADMIN</span></div>
      <div class="row" style="margin-top:10px;flex-wrap:wrap">
        <button class="btn danger" data-action="danger-external">全局关闭外部解析</button>
        <button class="btn danger" data-action="danger-purge">暂停注销清理任务</button>
      </div>
    </div>
    <div class="row" style="margin-top:12px">
      <button class="btn lime" data-action="save-settings">保存设置</button>
      <span class="tiny muted">${state.settings.savedAt ? `已保存 ${esc(state.settings.savedAt)}` : '保存会写入审计日志；当前原型只保存在本机。'}</span>
    </div>`);
}

/* ============================================================
   Actions
   ============================================================ */

function handleClick(event) {
  const target = event.target.closest('[data-action]');
  if (!target) return;
  const action = target.dataset.action;
  const id = target.dataset.id;
  switch (action) {
    case 'navigate': navigate(target.dataset.view || 'overview'); break;
    case 'refresh': render(); showToast('数据已刷新（演示数据）'); break;
    case 'login': doLogin(); break;
    case 'open-logout': openLogoutModal(); break;
    case 'confirm-logout': confirmLogout(); break;
    case 'close-modal': closeModal(); break;
    case 'close-drawer': closeDrawer(); break;
    case 'page': {
      const scope = target.dataset.scope;
      if (filters[scope]) filters[scope].page = Math.max(0, Number(target.dataset.page || 0));
      renderView();
      break;
    }
    case 'export-users': exportUsers(); break;
    case 'open-user': openUserDrawer(id); break;
    case 'disable-user': confirmUserStatus(id, 'disable'); break;
    case 'enable-user': confirmUserStatus(id, 'enable'); break;
    case 'export-user': createUserExport(id); break;
    case 'delete-user': confirmDeleteUser(id); break;
    case 'confirm-disable-user': setUserStatus(id, 'DISABLED'); break;
    case 'confirm-enable-user': setUserStatus(id, 'ACTIVE'); break;
    case 'confirm-delete-user': confirmDeleteUserAction(id); break;
    case 'open-parse': openParseDrawer(id); break;
    case 'retry-parse': retryParse(id); break;
    case 'rule-parse': ruleParse(id); break;
    case 'open-match': openMatchDrawer(id); break;
    case 'review-match': reviewMatch(id); break;
    case 'flag-match': flagMatch(id); break;
    case 'set-rule-tab': filters.rules.tab = target.dataset.tab || 'job_family'; renderRules(); break;
    case 'new-rule-version': openNewRuleModal(); break;
    case 'save-rule-version': saveNewRuleVersion(); break;
    case 'diff-rule': openRuleDiff(id); break;
    case 'publish-rule': confirmRulePublish(id, false); break;
    case 'rollback-rule': confirmRulePublish(id, true); break;
    case 'confirm-publish-rule': publishRule(id, false); break;
    case 'confirm-rollback-rule': publishRule(id, true); break;
    case 'export-audit': exportAudit(); break;
    case 'open-audit': openAuditDrawer(id); break;
    case 'set-request-tab': filters.requests.tab = target.dataset.tab || 'exports'; filters.requests.page = 0; renderRequests(); break;
    case 'open-request': openRequestDrawer(id, target.dataset.kind); break;
    case 'retry-export': retryExport(id); break;
    case 'deliver-export': deliverExport(id); break;
    case 'approve-delete': approveDeletion(id); break;
    case 'toggle-flag': toggleFlag(target.dataset.key); break;
    case 'save-settings': saveSettings(); break;
    case 'danger-external': confirmDanger('external'); break;
    case 'danger-purge': confirmDanger('purge'); break;
    case 'confirm-danger-external': applyDanger('external'); break;
    case 'confirm-danger-purge': applyDanger('purge'); break;
    default: break;
  }
}

function handleChange(event) {
  const target = event.target.closest('[data-filter]');
  if (!target) return;
  const scope = target.dataset.scope;
  const key = target.dataset.filter;
  if (!filters[scope]) return;
  filters[scope][key] = target.value;
  filters[scope].page = 0;
  renderView();
}

function handleInput(event) {
  const target = event.target.closest('[data-search]');
  if (!target) return;
  const scope = target.dataset.search;
  if (!filters[scope]) return;
  filters[scope].q = target.value;
  filters[scope].page = 0;
  renderView();
  const input = $(`[data-search="${scope}"]`);
  if (input) {
    input.focus();
    const length = input.value.length;
    input.setSelectionRange(length, length);
  }
}

function confirmModal({ title, text, action, id, kind, label, danger, extra }) {
  openModal(`
    <div class="modal-head"><div class="between"><div><div class="crumb">CONFIRM</div><h2>${esc(title)}</h2></div><button class="icon-btn" data-action="close-modal">✕</button></div></div>
    <div class="modal-body"><p class="tiny muted">${esc(text)}</p>${extra || ''}</div>
    <div class="modal-foot"><button class="btn secondary" data-action="close-modal">取消</button><button class="btn ${danger ? 'danger' : ''}" data-action="${action}" data-id="${id || ''}" data-kind="${kind || ''}">${esc(label || '确认')}</button></div>`);
}

function openUserDrawer(userId) {
  const user = userById(userId);
  if (!user) return;
  const audit = state.audit.filter(item => item.userId === user.id).slice(0, 5);
  const requests = [...state.exports.filter(item => item.userId === user.id), ...state.deletions.filter(item => item.userId === user.id)].slice(0, 5);
  openDrawer(`user:${user.id}`, `
    <div class="drawer-head"><div><div class="crumb">USER</div><h2>${esc(user.name)}</h2><div class="tiny muted" style="margin-top:3px">${esc(user.id)} · ${esc(user.openid)}</div></div><button class="icon-btn" data-action="close-drawer">✕</button></div>
    <div class="drawer-body">
      <div class="row" style="justify-content:space-between">${userStatusPill(user.status)}<span class="tag">${esc(user.note || '无备注')}</span></div>
      <div class="detail-grid">
        <div class="detail-item"><div class="k">注册时间</div><div class="v">${fmtDateTime(user.createdAt)}</div></div>
        <div class="detail-item"><div class="k">最近活跃</div><div class="v">${fmtDateTime(user.lastActiveAt)}</div></div>
        <div class="detail-item"><div class="k">岗位 / 投递</div><div class="v">${user.jobs} / ${user.apps}</div></div>
        <div class="detail-item"><div class="k">能力条目</div><div class="v">${user.resumeItems} 条</div></div>
      </div>
      <div class="notice" style="margin-top:10px">管理端不展示简历、JD 全文或模型请求原文。需要材料时走用户数据导出工单。</div>
      <div class="section-head"><b>数据权利</b></div>
      <div class="mini-list">
        <div class="mini-row"><span>外部模型解析</span>${user.externalParse ? statusPill('已授权', 'green') : statusPill('未授权', 'neutral')}</div>
        <div class="mini-row"><span>微信通知</span>${user.wechat ? statusPill('已授权', 'green') : statusPill('未授权', 'neutral')}</div>
        <div class="mini-row"><span>待删除时间</span><span>${user.pendingDeleteAt ? fmtDateTime(user.pendingDeleteAt) : '—'}</span></div>
      </div>
      <div class="section-head"><b>最近操作</b></div>
      <div class="mini-list">${audit.map(item => `<div class="mini-row"><span>${esc(ACTION_LABEL[item.action] || item.action)}</span><span class="muted">${fmtDateTime(item.at)}</span></div>`).join('') || '<p class="tiny muted">暂无记录。</p>'}</div>
      <div class="section-head"><b>数据工单</b></div>
      <div class="mini-list">${requests.map(item => `<div class="mini-row"><span>${esc(item.id)} · ${item.status ? requestPill(item.status) : ''}</span><span class="muted">${fmtDateTime(item.requestedAt)}</span></div>`).join('') || '<p class="tiny muted">暂无工单。</p>'}</div>
    </div>
    <div class="drawer-foot">
      ${user.status === 'ACTIVE' ? `<button class="btn danger small" data-action="disable-user" data-id="${user.id}">禁用账号</button>` : user.status === 'DISABLED' ? `<button class="btn small" data-action="enable-user" data-id="${user.id}">启用账号</button>` : ''}
      <button class="btn secondary small" data-action="export-user" data-id="${user.id}">创建导出工单</button>
      ${user.status !== 'PENDING_DELETE' && user.status !== 'DELETED' ? `<button class="btn danger small" data-action="delete-user" data-id="${user.id}">申请删除</button>` : ''}
    </div>`);
}

function openParseDrawer(parseId) {
  const item = parseById(parseId);
  if (!item) return;
  const detail = {
    task_id: item.id,
    user_id: item.userId,
    job: item.job,
    engine: item.engine,
    status: item.status,
    error_type: item.error,
    confidence: item.confidence,
    latency_ms: item.latency,
    tokens: item.tokens,
    cost_cny: item.cost,
    retry_count: item.retries,
    redacted_excerpt: '某科技公司 · 杭州 · 20-35K · 要求 Java / Spring Boot / Kafka；原文已脱敏，不展示全文。'
  };
  openDrawer(`parse:${item.id}`, `
    <div class="drawer-head"><div><div class="crumb">PARSE TASK</div><h2>${esc(item.job)}</h2><div class="tiny muted" style="margin-top:3px">${esc(item.id)} · ${esc(item.user)}</div></div><button class="icon-btn" data-action="close-drawer">✕</button></div>
    <div class="drawer-body">
      <div class="row" style="justify-content:space-between">${parseStatusPill(item.status)}<span class="tag">${esc(item.engine)}</span></div>
      <div class="detail-grid">
        <div class="detail-item"><div class="k">置信度</div><div class="v">${Math.round(item.confidence * 100)}%</div></div>
        <div class="detail-item"><div class="k">耗时</div><div class="v">${(item.latency / 1000).toFixed(1)}s</div></div>
        <div class="detail-item"><div class="k">token</div><div class="v">${item.tokens || '—'}</div></div>
        <div class="detail-item"><div class="k">成本</div><div class="v">${item.cost ? '¥' + item.cost.toFixed(2) : '—'}</div></div>
        <div class="detail-item"><div class="k">错误</div><div class="v">${esc(PARSE_ERROR[item.error] || item.error)}</div></div>
        <div class="detail-item"><div class="k">重试</div><div class="v">${item.retries} 次</div></div>
      </div>
      <div class="section-head"><b>脱敏摘要</b></div>
      <div class="code-box">${esc(JSON.stringify(detail, null, 2))}</div>
      <div class="notice" style="margin-top:10px">管理端不展示 JD 全文；重试不重复计费，规则模式不调用外部模型。</div>
    </div>
    <div class="drawer-foot">
      ${item.status === 'FAILED' || item.status === 'TIMEOUT' ? `<button class="btn small" data-action="retry-parse" data-id="${item.id}">重试解析</button>` : ''}
      ${item.engine === 'LLM' ? `<button class="btn secondary small" data-action="rule-parse" data-id="${item.id}">切换规则模式</button>` : ''}
    </div>`);
}

function openMatchDrawer(matchId) {
  const item = matchById(matchId);
  if (!item) return;
  openDrawer(`match:${item.id}`, `
    <div class="drawer-head"><div><div class="crumb">MATCH REPORT</div><h2>${esc(item.job)}</h2><div class="tiny muted" style="margin-top:3px">${esc(item.id)} · ${esc(item.user)}</div></div><button class="icon-btn" data-action="close-drawer">✕</button></div>
    <div class="drawer-body">
      <div class="row" style="justify-content:space-between">${reviewPill(item.review)}<span class="tag">${esc(item.engine)}</span></div>
      <div class="detail-grid">
        <div class="detail-item"><div class="k">匹配分</div><div class="v">${item.score}</div></div>
        <div class="detail-item"><div class="k">原始分</div><div class="v">${item.rawScore}</div></div>
        <div class="detail-item"><div class="k">要求覆盖</div><div class="v">${Math.round(item.coverage * 100)}%</div></div>
        <div class="detail-item"><div class="k">硬门槛</div><div class="v">${Math.round(item.gate * 100)}%</div></div>
        <div class="detail-item"><div class="k">证据条数</div><div class="v">${item.evidence} 条</div></div>
        ${item.capScore != null ? `<div class="detail-item"><div class="k">封顶分</div><div class="v">${item.capScore}</div></div>` : ''}
      </div>
      <div class="helper" style="margin-top:10px">匹配分按 70% 要求覆盖 + 30% 硬门槛计算：${Math.round(item.coverage * 100)}% × 70 + ${Math.round(item.gate * 100)}% × 30 = ${item.rawScore}。${item.capScore != null ? `封顶后为 ${item.score}，原因：${esc(item.capReason || '未记录')}。` : '本报告未封顶。'} 这里只展示分数和计数，不展示简历条目原文。</div>
      <div class="section-head"><b>复核建议</b></div>
      <div class="mini-list">
        <div class="mini-row"><span>分数是否可复算</span><span>${item.score === formulaScore(item.coverage, item.gate) ? '是 · 70/30 公式' : '否 · 需复核'}</span></div>
        <div class="mini-row"><span>证据是否可定位</span><span>${item.evidence >= 3 ? '通过' : '不足'}</span></div>
        <div class="mini-row"><span>低置信度要求</span><span>${item.review === 'FLAGGED' ? '已标记' : '未标记'}</span></div>
      </div>
    </div>
    <div class="drawer-foot">
      ${item.review !== 'REVIEWED' ? `<button class="btn small" data-action="review-match" data-id="${item.id}">标记已复核</button>` : ''}
      ${item.review !== 'FLAGGED' ? `<button class="btn danger small" data-action="flag-match" data-id="${item.id}">标记问题</button>` : ''}
    </div>`);
}

function openAuditDrawer(auditId) {
  const item = state.audit.find(log => log.id === auditId);
  if (!item) return;
  const payload = {
    id: item.id, at: item.at, actor: item.actor, role: item.role,
    action: item.action, resource: item.resource, user_id: item.userId,
    request_id: item.requestId, ip: item.ip, result: item.result
  };
  openDrawer(`audit:${item.id}`, `
    <div class="drawer-head"><div><div class="crumb">AUDIT LOG</div><h2>${esc(ACTION_LABEL[item.action] || item.action)}</h2><div class="tiny muted" style="margin-top:3px">${esc(item.id)} · ${fmtDateTime(item.at)}</div></div><button class="icon-btn" data-action="close-drawer">✕</button></div>
    <div class="drawer-body">
      <div class="row" style="justify-content:space-between">${resultPill(item.result)}<span class="tag">${esc(item.role)}</span></div>
      <div class="section-head"><b>审计载荷</b></div>
      <div class="code-box">${esc(JSON.stringify(payload, null, 2))}</div>
      <div class="notice" style="margin-top:10px">审计日志只记录操作者、资源 ID、事件类型和时间，不记录 JD、简历或模型请求全文。</div>
    </div>`);
}

function openRequestDrawer(requestId, kind) {
  if (kind === 'export') {
    const item = exportById(requestId);
    if (!item) return;
    openDrawer(`export:${item.id}`, `
      <div class="drawer-head"><div><div class="crumb">EXPORT REQUEST</div><h2>${esc(item.id)}</h2><div class="tiny muted" style="margin-top:3px">${esc(requestUserLabel(item))}</div></div><button class="icon-btn" data-action="close-drawer">✕</button></div>
      <div class="drawer-body">
        <div class="row" style="justify-content:space-between">${requestPill(item.status)}<span class="tag">${esc(item.format)}</span></div>
        <div class="detail-grid">
          <div class="detail-item"><div class="k">申请时间</div><div class="v">${fmtDateTime(item.requestedAt)}</div></div>
          <div class="detail-item"><div class="k">过期时间</div><div class="v">${fmtDateTime(item.expiresAt)}</div></div>
          <div class="detail-item"><div class="k">文件大小</div><div class="v">${esc(item.size)}</div></div>
          <div class="detail-item"><div class="k">用户</div><div class="v">${esc(requestUserLabel(item))}</div></div>
        </div>
        ${isAnonymousRequest(item) ? '<div class="notice" style="margin-top:10px">该用户已完成清理，工单保留脱敏记录，不再关联用户详情。</div>' : ''}
        <div class="helper" style="margin-top:10px">导出文件由系统生成；管理员只处理状态，不直接查看用户数据。</div>
      </div>
      <div class="drawer-foot">${item.status === 'FAILED' ? `<button class="btn small" data-action="retry-export" data-id="${item.id}">重试</button>` : ''}${item.status === 'DONE' ? `<button class="btn small" data-action="deliver-export" data-id="${item.id}">标记已交付</button>` : ''}</div>`);
  } else {
    const item = deletionById(requestId);
    if (!item) return;
    openDrawer(`deletion:${item.id}`, `
      <div class="drawer-head"><div><div class="crumb">DELETE REQUEST</div><h2>${esc(item.id)}</h2><div class="tiny muted" style="margin-top:3px">${esc(requestUserLabel(item))}</div></div><button class="icon-btn" data-action="close-drawer">✕</button></div>
      <div class="drawer-body">
        <div class="row" style="justify-content:space-between">${requestPill(item.status)}<span class="tag">${esc(item.reason)}</span></div>
        <div class="detail-grid">
          <div class="detail-item"><div class="k">申请时间</div><div class="v">${fmtDateTime(item.requestedAt)}</div></div>
          <div class="detail-item"><div class="k">冷静期结束</div><div class="v">${fmtDateTime(item.purgeAt)}</div></div>
        </div>
        ${isAnonymousRequest(item) ? '<div class="notice" style="margin-top:10px">该用户已完成清理，工单保留最终状态，不再关联用户详情。</div>' : ''}
        <div class="notice" style="margin-top:10px">删除必须在冷静期结束后处理；管理员不能提前清理，也不能查看简历全文。</div>
      </div>
      <div class="drawer-foot">${item.status === 'COOLING' ? `<button class="btn danger small" data-action="approve-delete" data-id="${item.id}">到期清理</button>` : ''}</div>`);
  }
}

function confirmUserStatus(userId, mode) {
  const user = userById(userId);
  if (!user) return;
  confirmModal({
    title: mode === 'disable' ? '禁用这个账号？' : '启用这个账号？',
    text: mode === 'disable' ? '禁用后用户无法登录，但数据保留；操作会写入审计日志。' : '启用后用户可以重新登录；操作会写入审计日志。',
    action: mode === 'disable' ? 'confirm-disable-user' : 'confirm-enable-user',
    id: userId,
    label: mode === 'disable' ? '确认禁用' : '确认启用',
    danger: mode === 'disable'
  });
}
function setUserStatus(userId, status) {
  const user = userById(userId);
  if (!user) return;
  user.status = status;
  addAudit(status === 'DISABLED' ? 'USER_DISABLE' : 'USER_ENABLE', `user:${user.id}`, user.id);
  save();
  closeModal();
  render();
  if (drawerKey === `user:${user.id}`) openUserDrawer(user.id);
  showToast(status === 'DISABLED' ? '账号已禁用' : '账号已启用');
}
function createUserExport(userId) {
  const user = userById(userId);
  if (!user) return;
  const request = {
    id: uid('e'), userId: user.id, user: user.name, format: 'JSON', status: 'DONE',
    requestedAt: `${todayISO()} ${nowTime()}`, expiresAt: at(7, nowTime()), size: '2.1 MB'
  };
  state.exports.unshift(request);
  addAudit('EXPORT_CREATE', `user:${user.id}`, user.id);
  save();
  closeDrawer();
  render();
  showToast('导出工单已创建，可在数据工单中查看');
}
function confirmDeleteUser(userId) {
  const user = userById(userId);
  if (!user) return;
  confirmModal({
    title: '为用户申请删除？',
    text: '会创建 7 天冷静期删除工单；冷静期内用户可撤销。管理员不能提前清理。',
    action: 'confirm-delete-user',
    id: userId,
    label: '创建删除工单',
    danger: true
  });
}
function confirmDeleteUserAction(userId) {
  const user = userById(userId);
  if (!user) return;
  user.status = 'PENDING_DELETE';
  user.pendingDeleteAt = at(7, nowTime());
  state.deletions.unshift({
    id: uid('d'), userId: user.id, user: user.name, status: 'COOLING',
    requestedAt: `${todayISO()} ${nowTime()}`, purgeAt: user.pendingDeleteAt,
    reason: '管理员代用户申请'
  });
  addAudit('DELETE_REQUEST', `user:${user.id}`, user.id);
  save();
  closeModal();
  render();
  showToast('删除工单已创建，进入 7 天冷静期');
}
function retryParse(parseId) {
  const item = parseById(parseId);
  if (!item) return;
  item.status = 'RUNNING';
  save();
  render();
  showToast('已加入重试队列');
  setTimeout(() => {
    item.status = 'DONE';
    item.confidence = 0.9;
    item.latency = 6800;
    item.error = 'NONE';
    item.retries += 1;
    addAudit('PARSE_RETRY', `parse:${item.id}`, item.userId);
    save();
    render();
    if (drawerKey === `parse:${item.id}`) openParseDrawer(item.id);
    showToast('重试完成，未重复计费');
  }, 700);
}
function ruleParse(parseId) {
  const item = parseById(parseId);
  if (!item) return;
  item.engine = 'RULE';
  item.status = 'DONE';
  item.confidence = 0.7;
  item.latency = 820;
  item.cost = 0;
  item.error = 'NONE';
  addAudit('PARSE_RETRY', `parse:${item.id}`, item.userId);
  save();
  render();
  if (drawerKey === `parse:${item.id}`) openParseDrawer(item.id);
  showToast('已切换到规则模式，不调用外部模型');
}
function reviewMatch(matchId) {
  const item = matchById(matchId);
  if (!item) return;
  item.review = 'REVIEWED';
  addAudit('MATCH_REVIEW', `match:${item.id}`, item.userId);
  save();
  render();
  if (drawerKey === `match:${item.id}`) openMatchDrawer(item.id);
  showToast('报告已标记为已复核');
}
function flagMatch(matchId) {
  const item = matchById(matchId);
  if (!item) return;
  item.review = 'FLAGGED';
  addAudit('MATCH_REVIEW', `match:${item.id}`, item.userId);
  save();
  render();
  if (drawerKey === `match:${item.id}`) openMatchDrawer(item.id);
  showToast('报告已标记问题，进入人工复核');
}
function openNewRuleModal() {
  const type = filters.rules.tab;
  openModal(`
    <div class="modal-head"><div class="between"><div><div class="crumb">NEW RULE VERSION</div><h2>新建${type === 'job_family' ? '岗位族规则' : '技能别名'}版本</h2></div><button class="icon-btn" data-action="close-modal">✕</button></div></div>
    <div class="modal-body">
      <div class="field"><span>版本号</span><input class="input" id="rule-version" placeholder="例如：v14"></div>
      <div class="field"><span>规则数量</span><input class="input" id="rule-count" type="number" value="${type === 'job_family' ? 88 : 220}"></div>
      <div class="field"><span>变更说明</span><textarea class="textarea" id="rule-note" placeholder="新增 AI 应用开发；移除传统运维"></textarea></div>
    </div>
    <div class="modal-foot"><button class="btn secondary" data-action="close-modal">取消</button><button class="btn" data-action="save-rule-version">创建草稿</button></div>`);
}
function saveNewRuleVersion() {
  const type = filters.rules.tab;
  const version = $('#rule-version')?.value.trim();
  const count = Number($('#rule-count')?.value || 0);
  const note = $('#rule-note')?.value.trim() || '新建草稿';
  if (!version) { showToast('请填写版本号'); return; }
  state.rules.unshift({
    id: uid('r'), type, name: type === 'job_family' ? '岗位族规则' : '技能别名词典',
    version, count, status: 'DRAFT', updatedBy: state.admin.name,
    updatedAt: `${todayISO()} ${nowTime()}`, diff: { added: note ? [note] : [], removed: [] }
  });
  addAudit('SETTINGS_UPDATE', `rule:${type}:${version}`, null);
  save();
  closeModal();
  renderRules();
  showToast('规则草稿已创建');
}
function openRuleDiff(ruleId) {
  const item = ruleById(ruleId);
  if (!item) return;
  openModal(`
    <div class="modal-head"><div class="between"><div><div class="crumb">RULE DIFF</div><h2>${esc(item.version)} · ${esc(item.name)}</h2></div><button class="icon-btn" data-action="close-modal">✕</button></div></div>
    <div class="modal-body">
      <div class="section-head" style="margin-top:0"><b>新增</b></div>
      <div>${(item.diff?.added || []).map(text => `<span class="tag">${esc(text)}</span>`).join('') || '<span class="tiny muted">无新增</span>'}</div>
      <div class="section-head"><b>移除</b></div>
      <div>${(item.diff?.removed || []).map(text => `<span class="tag" style="color:var(--red)">${esc(text)}</span>`).join('') || '<span class="tiny muted">无移除</span>'}</div>
      <div class="notice" style="margin-top:12px">发布只影响之后的解析与分类，不回溯修改历史报告。</div>
    </div>
    <div class="modal-foot"><button class="btn secondary" data-action="close-modal">关闭</button></div>`);
}
function confirmRulePublish(ruleId, isRollback) {
  const item = ruleById(ruleId);
  if (!item) return;
  confirmModal({
    title: isRollback ? `回滚到 ${item.version}？` : `发布 ${item.version}？`,
    text: isRollback ? '会以该版本为内容创建一个新的发布版本，旧版本保留。' : '发布后新的解析任务会使用该版本，历史报告不回溯修改。',
    action: isRollback ? 'confirm-rollback-rule' : 'confirm-publish-rule',
    id: ruleId,
    label: isRollback ? '确认回滚' : '确认发布',
    danger: isRollback
  });
}
function publishRule(ruleId, isRollback) {
  const item = ruleById(ruleId);
  if (!item) return;
  state.rules.filter(rule => rule.type === item.type && rule.status === 'PUBLISHED').forEach(rule => { rule.status = 'ARCHIVED'; });
  if (isRollback) {
    item.status = 'ARCHIVED';
    state.rules.unshift({
      ...deepCopy(item), id: uid('r'), version: item.version + '-rollback',
      status: 'PUBLISHED', updatedBy: state.admin.name, updatedAt: `${todayISO()} ${nowTime()}`
    });
  } else {
    item.status = 'PUBLISHED';
    item.updatedAt = `${todayISO()} ${nowTime()}`;
    item.updatedBy = state.admin.name;
  }
  addAudit(isRollback ? 'RULE_ROLLBACK' : 'RULE_PUBLISH', `rule:${item.id}`, null);
  save();
  closeModal();
  renderRules();
  showToast(isRollback ? '规则已回滚并发布' : '规则已发布');
}
function toggleFlag(key) {
  if (!(key in state.settings.flags)) return;
  state.settings.flags[key] = !state.settings.flags[key];
  save();
  renderSettings();
  showToast(state.settings.flags[key] ? '开关已开启' : '开关已关闭');
}
function saveSettings() {
  const budget = Number($('#setting-budget')?.value || state.settings.model.dailyBudget);
  const timeout = Number($('#setting-timeout')?.value || state.settings.model.timeout);
  const provider = $('#setting-provider')?.value.trim() || state.settings.model.provider;
  const region = $('#setting-region')?.value.trim() || state.settings.model.region;
  const fallback = $('#setting-fallback')?.value || state.settings.model.fallback;
  state.settings.model = { ...state.settings.model, dailyBudget: budget, timeout, provider, region, fallback };
  state.settings.savedAt = `${todayISO()} ${nowTime()}`;
  state.settings.retention = {
    auditDays: Number($('#setting-audit')?.value || state.settings.retention.auditDays),
    analyzerDays: Number($('#setting-analyzer')?.value || state.settings.retention.analyzerDays),
    backupDays: Number($('#setting-backup')?.value || state.settings.retention.backupDays)
  };
  addAudit('SETTINGS_UPDATE', 'settings:model', null);
  save();
  renderSettings();
  showToast('设置已保存并写入审计日志');
}
function confirmDanger(kind) {
  const external = kind === 'external';
  confirmModal({
    title: external ? '全局关闭外部解析？' : '暂停注销清理任务？',
    text: external ? '所有新解析会切到规则模式，外部模型调用立即停止；恢复需要再次手动开启。' : '冷静期结束的账号不会自动清理，工单会保持待清理状态。',
    action: external ? 'confirm-danger-external' : 'confirm-danger-purge',
    label: '确认执行',
    danger: true
  });
}
function applyDanger(kind) {
  if (kind === 'external') {
    state.settings.flags.externalParse = false;
    addAudit('SETTINGS_UPDATE', 'settings:external-parse', null);
    showToast('外部解析已全局关闭');
  } else {
    state.settings.flags.purgeJob = false;
    addAudit('SETTINGS_UPDATE', 'settings:purge-job', null);
    showToast('注销清理任务已暂停');
  }
  save();
  closeModal();
  renderSettings();
}
function exportUsers() {
  const rows = state.users.map(user => [user.id, user.name, user.openid, USER_STATUS[user.status], fmtDate(user.createdAt), fmtDateTime(user.lastActiveAt), user.jobs, user.apps]);
  downloadFile('offerdesk-users.csv', '\ufeff' + toCSV(['user_id', 'name', 'openid', 'status', 'created_at', 'last_active', 'jobs', 'apps'], rows), 'text/csv;charset=utf-8');
  addAudit('EXPORT_CREATE', 'admin:user-list', null);
  save();
  showToast('用户列表已导出（脱敏）');
}
function exportAudit() {
  const filter = filters.audit;
  let rows = state.audit.slice();
  if (filter.q) rows = rows.filter(item => `${item.actor} ${item.resource} ${item.user} ${item.requestId}`.toLowerCase().includes(filter.q.toLowerCase()));
  if (filter.action !== 'ALL') rows = rows.filter(item => item.action === filter.action);
  if (filter.result !== 'ALL') rows = rows.filter(item => item.result === filter.result);
  const data = rows.map(item => [item.at, item.actor, item.role, item.action, item.resource, item.user, item.requestId, item.ip, item.result]);
  downloadFile('offerdesk-audit.csv', '\ufeff' + toCSV(['at', 'actor', 'role', 'action', 'resource', 'user', 'request_id', 'ip', 'result'], data), 'text/csv;charset=utf-8');
  showToast('审计日志已导出');
}
function toCSV(headers, rows) {
  const cell = value => `"${String(value ?? '').replace(/"/g, '""')}"`;
  return [headers.map(cell).join(','), ...rows.map(row => row.map(cell).join(','))].join('\n');
}
function deepCopy(value) { return JSON.parse(JSON.stringify(value)); }
function retryExport(exportId) {
  const item = exportById(exportId);
  if (!item) return;
  item.status = 'RUNNING';
  save();
  renderRequests();
  showToast('导出任务已重新排队');
  setTimeout(() => {
    item.status = 'DONE';
    item.size = '2.6 MB';
    save();
    renderRequests();
    if (drawerKey === `export:${item.id}`) openRequestDrawer(item.id, 'export');
    showToast('导出已重新生成');
  }, 700);
}
function deliverExport(exportId) {
  const item = exportById(exportId);
  if (!item) return;
  item.status = 'DELIVERED';
  save();
  renderRequests();
  if (drawerKey === `export:${item.id}`) openRequestDrawer(item.id, 'export');
  showToast('导出工单已标记为已交付');
}
function approveDeletion(deletionId) {
  const item = deletionById(deletionId);
  if (!item) return;
  const purgeDate = String(item.purgeAt).slice(0, 10);
  if (purgeDate > todayISO()) {
    showToast('冷静期尚未结束，不能提前清理');
    return;
  }
  item.status = 'PURGE_QUEUED';
  const user = userById(item.userId);
  if (user) user.status = 'PENDING_DELETE';
  addAudit('DELETE_APPROVE', `user:${item.userId}`, item.userId);
  save();
  renderRequests();
  if (drawerKey === `deletion:${item.id}`) openRequestDrawer(item.id, 'deletion');
  showToast('已加入清理队列');
  setTimeout(() => {
    item.status = 'PURGED';
    item.userId = null;
    item.user = null;
    if (user) user.status = 'DELETED';
    save();
    renderRequests();
    if (drawerKey === `deletion:${item.id}`) openRequestDrawer(item.id, 'deletion');
    showToast('账号业务数据已清理，工单已脱敏保留');
  }, 800);
}
function openLogoutModal() {
  confirmModal({
    title: '退出运营后台？',
    text: '只结束当前会话，演示数据保留在本机。',
    action: 'confirm-logout',
    label: '确认退出'
  });
}
function confirmLogout() {
  state.loggedIn = false;
  save();
  closeModal();
  closeDrawer();
  renderLogin();
  showToast('已退出运营后台');
}
function doLogin() {
  state.loggedIn = true;
  save();
  navigate('overview');
  render();
  showToast('已进入运营后台');
}

start();

function start() {
  parseRoute();
  render();
  window.addEventListener('hashchange', () => { parseRoute(); render(); window.scrollTo({ top: 0, behavior: 'instant' }); });
  document.addEventListener('click', handleClick);
  document.addEventListener('change', handleChange);
  document.addEventListener('input', handleInput);
  document.addEventListener('keydown', event => { if (event.key === 'Escape') { closeModal(); closeDrawer(); } });
  $('#drawer-layer').addEventListener('click', event => { if (event.target === $('#drawer-layer')) closeDrawer(); });
  $('#modal-layer').addEventListener('click', event => { if (event.target === $('#modal-layer')) closeModal(); });
}

})();

