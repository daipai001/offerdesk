(() => {
'use strict';

/* ============================================================
   OfferDesk 用户端 PC 版 · 可操作原型
   对齐：PRD v0.3.10 / 接口 v1.9.1 / schema v1.9 / 原型 v2.1
   评分：70% 要求覆盖 + 30% 硬门槛；接近封顶 75，不满足封顶 60
   ============================================================ */

const STORE_KEY = 'offerdesk_web_v1';
const STORE_VERSION = 1;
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
const fmtShort = value => {
  if (!value) return '—';
  const parts = String(value).slice(0, 10).split('-');
  return parts.length === 3 ? `${parts[1]}-${parts[2]}` : String(value);
};
const daysBetween = (a, b) => {
  if (!a || !b) return 0;
  const start = new Date(`${String(a).slice(0, 10)}T12:00:00`);
  const end = new Date(`${String(b).slice(0, 10)}T12:00:00`);
  return Math.round((end - start) / 86400000);
};
const dueLabel = value => {
  if (!value) return '待定';
  const diff = daysBetween(todayISO(), value);
  if (diff < 0) return `逾期 ${Math.abs(diff)} 天`;
  if (diff === 0) return '今天';
  if (diff === 1) return '明天';
  return `${diff} 天后`;
};
const uid = prefix => `${prefix || 'x'}_${Date.now().toString(36)}_${Math.random().toString(36).slice(2, 7)}`;
const deepCopy = value => JSON.parse(JSON.stringify(value));
const percent = value => `${Math.round((value || 0) * 100)}%`;

const STATUS_LABEL = {
  APPLIED: '已投', VIEWED: '已查看', ASSESSMENT: '笔试', TECH1: '一面',
  TECH2: '二面', HR: 'HR 面', OFFER: 'Offer', ACCEPTED: '已接受',
  DECLINED: '拒绝 Offer', REJECTED: '已拒', WITHDRAWN: '已放弃', NO_RESPONSE: '无响应'
};
const STATUS_CLASS = {
  APPLIED: 'neutral', VIEWED: 'blue', ASSESSMENT: 'orange', TECH1: 'blue',
  TECH2: 'blue', HR: 'green', OFFER: 'green', ACCEPTED: 'green',
  DECLINED: 'red', REJECTED: 'red', WITHDRAWN: 'neutral', NO_RESPONSE: 'orange'
};
const DECISION_LABEL = { UNDECIDED: '待评估', STASHED: '已暂存', APPLIED: '已投', ABANDONED: '已放弃' };
const DECISION_CLASS = { UNDECIDED: 'neutral', STASHED: 'orange', APPLIED: 'blue', ABANDONED: 'red' };
const COVERAGE_LABEL = { FULL: '覆盖', PARTIAL: '部分覆盖', MISSING: '缺失' };
const CHANNEL_LABEL = { BOSS: 'Boss直聘', OFFICIAL: '官网', REFERRAL: '内推', GROUP: '群聊', OTHER: '其他' };
const COVERAGE_CLASS = { FULL: 'green', PARTIAL: 'orange', MISSING: 'red' };
const GATE_LABEL = { PASS: '满足', CLOSE: '接近', FAIL: '不满足' };
const GATE_CLASS = { PASS: 'green', CLOSE: 'orange', FAIL: 'red' };
const REVIEW_STATUS = { HIGH: '高频', WATCH: '观察', MASTERED: '已掌握' };
const REVIEW_CLASS = { HIGH: 'red', WATCH: 'orange', MASTERED: 'green' };
const ENDED_STATUS = new Set(['ACCEPTED', 'DECLINED', 'REJECTED', 'WITHDRAWN']);
const STAGE_ORDER = ['APPLIED', 'VIEWED', 'ASSESSMENT', 'TECH1', 'TECH2', 'HR', 'OFFER'];
const TRANSITIONS = {
  APPLIED: ['VIEWED', 'ASSESSMENT', 'TECH1', 'REJECTED', 'WITHDRAWN', 'NO_RESPONSE'],
  VIEWED: ['ASSESSMENT', 'TECH1', 'REJECTED', 'NO_RESPONSE'],
  ASSESSMENT: ['TECH1', 'REJECTED', 'WITHDRAWN'],
  TECH1: ['TECH2', 'REJECTED', 'WITHDRAWN'],
  TECH2: ['HR', 'REJECTED', 'WITHDRAWN'],
  HR: ['OFFER', 'REJECTED', 'WITHDRAWN'],
  OFFER: ['ACCEPTED', 'DECLINED'],
  NO_RESPONSE: ['APPLIED'],
  ACCEPTED: [], DECLINED: [], REJECTED: [], WITHDRAWN: []
};

/* ---------- seed helpers ---------- */
let reqSeq = 0;
function R(text, kind, weight, coverage, confidence, evidence, tag, gateState = null) {
  return { id: 'req_' + (++reqSeq), text, kind, weight, coverage, confidence, evidence, tag, gateState };
}
function makeReqs(opts = {}) {
  const city = opts.city || '杭州';
  return [
    R('3 年以上 Java 开发经验', '必须', 3, opts.exp || 'PARTIAL', 0.93,
      opts.expEvidence || '项目与实习累计约 2 年，离 3 年还差 1 年', '经验', opts.expGate || 'CLOSE'),
    R('熟悉 Spring Boot / MyBatis', '必须', 3, opts.spring || 'FULL', 0.95,
      '订单中心与校园二手平台均使用 Spring Boot + MyBatis', 'Spring'),
    R('熟悉 Kafka / 消息队列，了解幂等与顺序性', '必须', 3, opts.mq || 'PARTIAL', 0.90,
      '有 RabbitMQ 解耦经验；Kafka 幂等与顺序性证据不足', '消息队列'),
    R('有分库分表实践经验', '加分', 1, opts.shard || 'MISSING', 0.71,
      '简历与能力库均未命中分片键、扩容或单表规模', '分库分表'),
    R('本科及以上学历', '必须', 3, 'FULL', 0.99, '2026 届本科，计算机相关专业', '学历', 'PASS'),
    R('高并发场景优化经验', '必须', 3, opts.concurrency || 'PARTIAL', 0.84,
      '峰值 3000 QPS；缺少压测方法和容量数据', '高并发'),
    R(`工作地点：${city}`, '必须', 1, 'FULL', 0.99, '目标城市一致，可到岗', '城市', 'PASS')
  ];
}
function EV(type, from, to, at, note) {
  return { id: uid('ev'), type, from, to, at, note };
}

function seedState() {
  const jobs = [
    {
      id: 'j1', company: '小红书', title: '服务端', city: '上海', salary: '28-45K·16薪',
      source: '内推', decision: 'APPLIED', family: '服务端', updatedAt: addDaysISO(-23),
      deadline: addDaysISO(-7), note: 'HR 面等结果',
      requirements: makeReqs({ city: '上海', expGate: 'PASS', shard: 'PARTIAL' })
    },
    {
      id: 'j2', company: '美团', title: '后端开发', city: '北京', salary: '25-40K·15薪',
      source: '内推', decision: 'APPLIED', family: 'Java 后端', updatedAt: addDaysISO(-14),
      deadline: addDaysISO(5), note: '二面结束，等结果',
      requirements: makeReqs({ city: '北京', expGate: 'PASS' })
    },
    {
      id: 'j3', company: '快手', title: 'Java 开发', city: '北京', salary: '24-40K·15薪',
      source: 'Boss', decision: 'APPLIED', family: 'Java 后端', updatedAt: addDaysISO(-2),
      deadline: addDaysISO(9), note: '已查看，尚未回复',
      requirements: makeReqs({ city: '北京', expGate: 'PASS', mq: 'MISSING', shard: 'MISSING' })
    },
    {
      id: 'j4', company: '字节跳动', title: 'Java 后端', city: '杭州', salary: '20-35K·14薪',
      source: 'Boss', decision: 'APPLIED', family: 'Java 后端', updatedAt: addDaysISO(-9),
      deadline: addDaysISO(6), note: 'HR 说这周安排笔试，重点看 Kafka 幂等和分库分表',
      requirements: makeReqs({ city: '杭州', expGate: 'CLOSE' })
    },
    {
      id: 'j5', company: '某某科技', title: '后端开发', city: '杭州', salary: '20-35K·14薪',
      source: '官网', decision: 'APPLIED', family: 'Java 后端', updatedAt: addDaysISO(-1),
      deadline: addDaysISO(12), note: '已投，等待筛选',
      requirements: makeReqs({ city: '杭州', expGate: 'CLOSE' })
    },
    {
      id: 'j6', company: '京东', title: '后端开发', city: '北京', salary: '18-30K·14薪',
      source: '官网', decision: 'APPLIED', family: 'Java 后端', updatedAt: addDaysISO(-3),
      deadline: addDaysISO(8), note: '官网投递，暂无回音',
      requirements: makeReqs({ city: '北京', expGate: 'CLOSE', mq: 'MISSING' })
    },
    {
      id: 'j7', company: '阿里云', title: '中间件开发', city: '杭州', salary: '22-38K·16薪',
      source: 'Boss', decision: 'APPLIED', family: '中间件', updatedAt: addDaysISO(-6),
      deadline: addDaysISO(1), note: '在线测评待完成',
      requirements: makeReqs({ city: '杭州', expGate: 'CLOSE', mq: 'MISSING', shard: 'MISSING', concurrency: 'MISSING' })
    },
    {
      id: 'j8', company: '某创业公司', title: 'Java 开发', city: '杭州', salary: '15-25K',
      source: 'Boss', decision: 'ABANDONED', family: 'Java 后端', updatedAt: addDaysISO(-28),
      deadline: addDaysISO(-12), note: 'HC 冻结',
      requirements: makeReqs({ city: '杭州', expGate: 'PASS', mq: 'MISSING', shard: 'MISSING', concurrency: 'MISSING' })
    },
    {
      id: 'j9', company: '某某科技', title: 'Java 后端', city: '杭州', salary: '20-35K·14薪',
      source: '官网', decision: 'UNDECIDED', family: 'Java 后端', updatedAt: todayISO(),
      deadline: addDaysISO(11), note: '新岗位，等待决策',
      requirements: makeReqs({ city: '杭州', expGate: 'CLOSE', shard: 'PARTIAL' })
    }
  ];

  const apps = [
    {
      id: 'a1', jobId: 'j1', currentStatus: 'HR', version: 6, appliedAt: addDaysISO(-23),
      channel: 'REFERRAL', resumeVersion: 'v3 · 后端增强版', note: 'HR 面等结果',
      events: [
        EV('APPLIED', null, 'APPLIED', addDaysISO(-23), '投递 · 内推 · 简历 v3'),
        EV('VIEWED', 'APPLIED', 'VIEWED', addDaysISO(-21), 'HR 已查看简历'),
        EV('ASSESSMENT', 'VIEWED', 'ASSESSMENT', addDaysISO(-18), '笔试完成 · 82 / 100'),
        EV('TECH1', 'ASSESSMENT', 'TECH1', addDaysISO(-14), '一面通过'),
        EV('TECH2', 'TECH1', 'TECH2', addDaysISO(-10), '二面结束'),
        EV('HR', 'TECH2', 'HR', addDaysISO(-4), 'HR 面已约')
      ]
    },
    {
      id: 'a2', jobId: 'j2', currentStatus: 'TECH2', version: 4, appliedAt: addDaysISO(-14),
      channel: 'REFERRAL', resumeVersion: 'v2 · 通用版', note: '二面结束，等结果',
      events: [
        EV('APPLIED', null, 'APPLIED', addDaysISO(-14), '投递 · 内推 · 简历 v2'),
        EV('VIEWED', 'APPLIED', 'VIEWED', addDaysISO(-12), 'HR 已查看'),
        EV('TECH1', 'VIEWED', 'TECH1', addDaysISO(-8), '一面通过'),
        EV('TECH2', 'TECH1', 'TECH2', addDaysISO(-4), '二面结束 · 等结果')
      ]
    },
    {
      id: 'a3', jobId: 'j3', currentStatus: 'VIEWED', version: 2, appliedAt: addDaysISO(-2),
      channel: 'BOSS', resumeVersion: 'v3 · 后端增强版', note: '已查看，尚未回复',
      events: [
        EV('APPLIED', null, 'APPLIED', addDaysISO(-2), '投递 · Boss · 简历 v3'),
        EV('VIEWED', 'APPLIED', 'VIEWED', addDaysISO(-1), 'HR 已查看简历')
      ]
    },
    {
      id: 'a4', jobId: 'j4', currentStatus: 'APPLIED', version: 1, appliedAt: addDaysISO(-9),
      channel: 'BOSS', resumeVersion: 'v3 · 后端增强版', note: 'HR 说这周安排笔试，重点看 Kafka 幂等和分库分表',
      events: [EV('APPLIED', null, 'APPLIED', addDaysISO(-9), '投递 · Boss · 简历 v3')]
    },
    {
      id: 'a5', jobId: 'j5', currentStatus: 'APPLIED', version: 1, appliedAt: addDaysISO(-1),
      channel: 'OFFICIAL', resumeVersion: 'v3 · 后端增强版', note: '已投，等待筛选',
      events: [EV('APPLIED', null, 'APPLIED', addDaysISO(-1), '投递 · 官网 · 简历 v3')]
    },
    {
      id: 'a6', jobId: 'j6', currentStatus: 'APPLIED', version: 1, appliedAt: addDaysISO(-3),
      channel: 'OFFICIAL', resumeVersion: 'v2 · 通用版', note: '官网投递，暂无回音',
      events: [EV('APPLIED', null, 'APPLIED', addDaysISO(-3), '投递 · 官网 · 简历 v2')]
    },
    {
      id: 'a7', jobId: 'j7', currentStatus: 'APPLIED', version: 2, appliedAt: addDaysISO(-6),
      channel: 'BOSS', resumeVersion: 'v3 · 后端增强版', note: '在线测评待完成',
      events: [
        EV('APPLIED', null, 'APPLIED', addDaysISO(-6), '投递 · Boss · 简历 v3'),
        EV('VIEWED', 'APPLIED', 'VIEWED', addDaysISO(-5), 'HR 已查看，发来测评链接')
      ]
    },
    {
      id: 'a8', jobId: 'j8', currentStatus: 'REJECTED', version: 2, appliedAt: addDaysISO(-28),
      channel: 'BOSS', resumeVersion: 'v1 · 通用版', note: 'HC 冻结',
      events: [
        EV('APPLIED', null, 'APPLIED', addDaysISO(-28), '投递 · Boss · 简历 v1'),
        EV('REJECTED', 'APPLIED', 'REJECTED', addDaysISO(-22), 'HR 回复：HC 冻结')
      ]
    }
  ];

  const tasks = [
    {
      id: 't1', jobId: 'j4', appId: 'a4', type: 'OVERDUE', title: '字节跳动 · 催一次进度',
      detail: '已投 9 天无回复，问一句进度', dueDate: addDaysISO(-1), done: false
    },
    {
      id: 't2', jobId: 'j7', appId: 'a7', type: 'DUE', title: '阿里云 · 完成在线笔试',
      detail: '测评链接已发来，截止到今天 18:00', dueDate: todayISO(), dueTime: '18:00', done: false
    },
    {
      id: 't3', jobId: 'j2', appId: 'a2', type: 'READY', title: '美团 · 发送感谢信',
      detail: '二面结束，补一句感谢并确认后续', dueDate: todayISO(), done: false
    },
    {
      id: 't4', jobId: 'j3', appId: 'a3', type: 'DUE', title: '快手 · 跟进查看结果',
      detail: '已查看未回复，三天后再问一次', dueDate: addDaysISO(3), done: false
    },
    {
      id: 't5', jobId: 'j1', appId: 'a1', type: 'READY', title: '小红书 · 准备 HR 面',
      detail: '整理项目证据和 3 个反问问题', dueDate: addDaysISO(1), done: false
    },
    {
      id: 't6', jobId: 'j9', appId: null, type: 'READY', title: '某某科技 · 完成岗位评估',
      detail: '新岗位还没有生成投递决策', dueDate: todayISO(), done: false
    }
  ];

  const resume = {
    fileName: '陈同学-后端开发-通用版.pdf',
    currentVersionId: 'v3',
    versions: [
      { id: 'v1', name: 'v1 · 通用版', createdAt: addDaysISO(-20), optimizedFor: '通用', isDefault: false },
      { id: 'v2', name: 'v2 · 通用版', createdAt: addDaysISO(-10), optimizedFor: '通用', isDefault: false },
      { id: 'v3', name: 'v3 · 后端增强版', createdAt: addDaysISO(-1), optimizedFor: 'Java 后端', isDefault: true }
    ],
    items: [
      {
        id: 'ri1', category: '项目', title: '订单中心 · 异步化改造',
        evidence: '负责订单与库存解耦：RabbitMQ 异步化，峰值 3000 QPS；用唯一键 + 状态机保证幂等，重复消费零事故；日处理 12 万单。',
        tags: ['RabbitMQ', '消息队列', '幂等', 'Spring Boot'], usedIn: 6
      },
      {
        id: 'ri2', category: '项目', title: 'MySQL 千万级订单表优化',
        evidence: '索引重构 + 覆盖索引，订单查询从 1.2s 降到 280ms；参与按 user_id 分 16 张表的方案评审和扩容演练。',
        tags: ['MySQL', '索引', '分库分表'], usedIn: 5
      },
      {
        id: 'ri3', category: '实习', title: '某厂后端实习（3 个月）',
        evidence: '负责交易链路的接口开发和联调；写过 Redis 缓存击穿兜底方案；参与一次线上问题排查。',
        tags: ['Java', 'Redis', '接口开发', '联调'], usedIn: 3
      },
      {
        id: 'ri4', category: '项目', title: '校园二手平台',
        evidence: 'Spring Boot + MyBatis + JWT 授权；日活 300，完成从 0 到 1 的上线和部署。',
        tags: ['Spring Boot', 'MyBatis', 'JWT'], usedIn: 2
      },
      {
        id: 'ri5', category: '技能', title: 'Java / Spring / MySQL / Redis / RabbitMQ',
        evidence: '两段项目经历 + 一段实习，能提供代码仓库、接口说明和压测记录。',
        tags: ['Java', 'Spring Boot', 'MySQL', 'Redis', 'RabbitMQ'], usedIn: 8
      },
      {
        id: 'ri6', category: '技能', title: '学生会技术部',
        evidence: '维护活动报名页和签到工具，与岗位方向关联较弱。',
        tags: ['前端', '组织协作'], usedIn: 0
      }
    ]
  };

  const reviews = [
    {
      id: 'rv1', question: '订单表怎么分库分表？跨库查询怎么处理？',
      companies: ['美团', '字节跳动', '小红书', '快手', '京东'], selfScore: 2,
      lastSeen: addDaysISO(-3), status: 'HIGH', issue: '分片键和扩容讲不清',
      action: '把分片键、扩容过程和监控指标串成 3 句话',
      questionText: '订单量上来以后，你们怎么分表？'
    },
    {
      id: 'rv2', question: '消息重复消费如何保证幂等？',
      companies: ['美团', '字节跳动', '阿里云', '小红书'], selfScore: 3,
      lastSeen: addDaysISO(-6), status: 'HIGH', issue: '只讲了唯一键，没讲失败重试和补偿',
      action: '补一句“唯一键 + 状态机 + 重试表”，并说明重复消息怎么落库',
      questionText: '如果同一条消息被投递两次，怎么保证不重复扣库存？'
    },
    {
      id: 'rv3', question: '分布式事务在项目中怎么落地？',
      companies: ['腾讯', '小红书', '京东'], selfScore: 1,
      lastSeen: addDaysISO(-8), status: 'WATCH', issue: 'TCC 和本地消息表分不清',
      action: '准备两个真实场景，分别说明一致性要求和失败补偿',
      questionText: '下单和扣库存跨服务，怎么保证最终一致？'
    },
    {
      id: 'rv4', question: '链路追踪怎么定位慢请求？',
      companies: ['快手', '腾讯'], selfScore: 2,
      lastSeen: addDaysISO(-10), status: 'WATCH', issue: '没有讲清 traceId 和 span 的关系',
      action: '用一次慢查询排查串起 traceId、日志和耗时分解',
      questionText: '线上接口突然变慢，你怎么定位是哪一段？'
    },
    {
      id: 'rv5', question: 'Redis 缓存击穿怎么处理？',
      companies: ['美团', '腾讯'], selfScore: 4,
      lastSeen: addDaysISO(-14), status: 'MASTERED', issue: '方案基本完整，缺少压测数据',
      action: '补一个热点 key 的 QPS 和过期时间设置',
      questionText: '热点 key 过期瞬间，大量请求打到数据库怎么办？'
    }
  ];

  const practice = [
    { id: 'p1', text: '把“分库分表”准备成一个完整例子', done: false },
    { id: 'p2', text: '分片方案要能讲清扩容过程', done: false },
    { id: 'p3', text: '分布式事务：TCC 与本地消息表各准备一个例子', done: false },
    { id: 'p4', text: '把“高并发”换成压测数字', done: false },
    { id: 'p5', text: '准备 3 个反问面试官的问题', done: true },
    { id: 'p6', text: '准备 KV 存储选型对比', done: false },
    { id: 'p7', text: '复盘 Redis 缓存击穿处理', done: true }
  ];

  return {
    version: STORE_VERSION,
    loggedIn: true,
    user: { name: '陈同学', initial: '陈', subtitle: '秋招 · 2026 届' },
    jobs,
    apps,
    tasks,
    resume,
    reviews,
    practice,
    analytics: {
      familyStats: [
        { family: 'Java 后端', applied: 12, interviewed: 3 },
        { family: '其他（混合）', applied: 36, interviewed: 6 },
        { family: '中间件', applied: 9, interviewed: 1 },
        { family: '数据开发', applied: 7, interviewed: 2 }
      ],
      keywordGaps: [
        { label: '分库分表', count: 14 },
        { label: 'Kafka 幂等', count: 11 },
        { label: '分布式事务', count: 9 },
        { label: 'K8s 部署', count: 7 },
        { label: '链路追踪', count: 5 }
      ]
    },
    settings: {
      reminders: { silent7d: true, interview3d: true, deadline24h: true, dailyLimit: true },
      externalParse: true
    },
    account: { state: 'active', deleteAt: null }
  };
}

/* ---------- state ---------- */
let state = loadState();
let route = { view: 'today', param: null };
let ledgerFilter = 'ALL';
let ledgerQuery = '';
let ledgerPage = 0;
let jobsFilter = 'ALL';
let jobsQuery = '';
let insightsRange = 30;
let resumeTab = 'items';
let resumeQuery = '';
let selectedResumeItemId = null;
let importTimer = null;
let drawerAppId = null;

function loadState() {
  try {
    const raw = localStorage.getItem(STORE_KEY);
    if (raw) {
      const parsed = JSON.parse(raw);
      if (parsed && parsed.version === STORE_VERSION && Array.isArray(parsed.jobs)) {
        const legacyChannel = { Boss: 'BOSS', 官网: 'OFFICIAL', 内推: 'REFERRAL', 其他: 'OTHER' };
        (parsed.apps || []).forEach(app => { if (legacyChannel[app.channel]) app.channel = legacyChannel[app.channel]; });
        return parsed;
      }
    }
  } catch (error) {
    console.warn('OfferDesk state load failed', error);
  }
  const seeded = seedState();
  try { localStorage.setItem(STORE_KEY, JSON.stringify(seeded)); } catch (error) {}
  return seeded;
}
function save() {
  try { localStorage.setItem(STORE_KEY, JSON.stringify(state)); } catch (error) {}
}
function jobById(id) { return state.jobs.find(job => job.id === id) || null; }
function appForJob(jobId) { return state.apps.find(app => app.jobId === jobId) || null; }
function appById(id) { return state.apps.find(app => app.id === id) || null; }
function openTasks() { return state.tasks.filter(task => !task.done); }
function activeApps() { return state.apps.filter(app => !ENDED_STATUS.has(app.currentStatus)); }
function taskCategory(task) {
  const diff = daysBetween(todayISO(), task.dueDate);
  if (diff < 0) return 'overdue';
  if (diff === 0) return 'today';
  return 'upcoming';
}
function statusForJob(job) {
  const app = appForJob(job.id);
  if (app) return { label: STATUS_LABEL[app.currentStatus] || app.currentStatus, cls: STATUS_CLASS[app.currentStatus] || 'neutral', app };
  return { label: DECISION_LABEL[job.decision] || '待评估', cls: DECISION_CLASS[job.decision] || 'neutral', app: null };
}
function statusPill(status, cls) {
  return `<span class="pill ${cls || 'neutral'}">${esc(STATUS_LABEL[status] || status)}</span>`;
}
function decisionPill(decision) {
  return `<span class="pill ${DECISION_CLASS[decision] || 'neutral'}">${esc(DECISION_LABEL[decision] || decision)}</span>`;
}
function nextActionForApp(app) {
  if (!app) return '查看报告';
  const days = daysBetween(app.appliedAt, todayISO());
  switch (app.currentStatus) {
    case 'APPLIED': return days >= 7 ? '催一次进度' : '等回复';
    case 'VIEWED': return '准备笔试';
    case 'ASSESSMENT': return '提交笔试';
    case 'TECH1': case 'TECH2': case 'HR': return '准备面试';
    case 'OFFER': return '确认 Offer';
    case 'NO_RESPONSE': return '重新激活';
    case 'ACCEPTED': return '已接受';
    case 'DECLINED': return '已拒绝';
    case 'REJECTED': return '已结束';
    case 'WITHDRAWN': return '已放弃';
    default: return '查看记录';
  }
}

function computeScore(job) {
  const reqs = job.requirements || [];
  if (!reqs.length) {
    return { points: 0, weightSum: 0, coverage: 0, gateScore: 0, gates: 0, raw: job.score || 0, cap: null, score: job.score || 0 };
  }
  const weightSum = reqs.reduce((sum, req) => sum + Number(req.weight || 0), 0) || 1;
  const points = reqs.reduce((sum, req) => {
    const coefficient = { FULL: 1, PARTIAL: .5, MISSING: 0 }[req.coverage] ?? 0;
    return sum + Number(req.weight || 0) * coefficient;
  }, 0);
  const coverage = points / weightSum;
  const gates = reqs.filter(req => req.gateState);
  const gateScore = gates.length
    ? gates.reduce((sum, req) => sum + ({ PASS: 1, CLOSE: .5, FAIL: 0 }[req.gateState] || 0), 0) / gates.length
    : 1;
  const raw = Math.round(100 * (.7 * coverage + .3 * gateScore));
  const hasFail = gates.some(req => req.gateState === 'FAIL');
  const hasClose = gates.some(req => req.gateState === 'CLOSE');
  const cap = hasFail ? 60 : hasClose ? 75 : null;
  return {
    points, weightSum, coverage, gateScore, gates: gates.length, raw, cap,
    score: cap ? Math.min(raw, cap) : raw
  };
}
function scoreClass(score) {
  if (score >= 75) return 'hot';
  if (score < 60) return 'low';
  return '';
}
function wilson(k, n) {
  if (!n) return [0, 0];
  const z = 1.96;
  const p = k / n;
  const denominator = 1 + z * z / n;
  const center = (p + z * z / (2 * n)) / denominator;
  const margin = z * Math.sqrt(p * (1 - p) / n + z * z / (4 * n * n)) / denominator;
  return [Math.max(0, center - margin), Math.min(1, center + margin)];
}

/* ---------- ui helpers ---------- */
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
function closeModal() {
  $('#modal-layer').classList.remove('open');
  if (importTimer) { clearInterval(importTimer); importTimer = null; }
}
function openDrawer(html) {
  $('#drawer').innerHTML = html;
  const layer = $('#drawer-layer');
  layer.classList.add('open');
  layer.setAttribute('aria-hidden', 'false');
}
function closeDrawer() {
  const layer = $('#drawer-layer');
  layer.classList.remove('open');
  layer.setAttribute('aria-hidden', 'true');
  drawerAppId = null;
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
function pendingBannerHTML() {
  if (state.account.state !== 'pendingDelete') return '';
  return `<div class="banner"><span>账号已进入 7 天冷静期，将于 ${esc(state.account.deleteAt || '')} 删除。期间可以撤销，也可以继续导出数据。</span>
    <button class="btn small secondary" data-action="undo-delete">撤销删除</button></div>`;
}
function setView(html) {
  $('#view').innerHTML = pendingBannerHTML() + html;
}

/* ---------- routing / shell ---------- */
const ROUTES = new Set(['today', 'ledger', 'insights', 'jobs', 'compare', 'resume', 'review', 'settings']);
const VIEW_META = {
  today: { crumb: '我的 / 今天', title: '今天该做', sub: '先处理逾期和到期，再打开新的岗位。站内任务始终可用。' },
  ledger: { crumb: 'WORKSPACE / 投递台账', title: '投递台账', sub: '所有岗位、投递状态和下一步动作在一张表里。' },
  insights: { crumb: 'WORKSPACE / 看板', title: '近 30 天', sub: '漏斗、回复率和岗位族对比；样本不足时只显示区间，不下结论。' },
  jobs: { crumb: 'WORKSPACE / 岗位库', title: '岗位库', sub: '岗位、匹配分和决策状态；打开一页就能重新核对要求。' },
  compare: { crumb: '岗位库 / JD 与简历对照', title: 'JD 与简历对照', sub: '逐条核对覆盖和硬门槛，分数按公开公式实时重算。' },
  resume: { crumb: '我的 / 我的简历', title: '简历条目', sub: '把“熟悉”改成可以追问的事实，匹配报告只引用这里。' },
  review: { crumb: '我的 / 复盘中心', title: '复盘与个人题库', sub: '记录挂在哪、被追问什么、下一次怎么答。' },
  settings: { crumb: '我的 / 设置', title: '设置', sub: '评分规则、提醒、数据与账号。' }
};
function parseRoute() {
  const raw = (location.hash || '#/today').replace(/^#\/?/, '');
  const [view, param] = raw.split('/');
  route = { view: ROUTES.has(view) ? view : 'today', param: param || null };
}
function navigate(view, param) {
  const hash = '#/' + view + (param ? '/' + param : '');
  if (location.hash === hash) { parseRoute(); render(); }
  else location.hash = hash;
}
function render() {
  if (!state.loggedIn) { renderLogin(); return; }
  $('#login-root').hidden = true;
  $('#app-root').hidden = false;
  $('#app-root').dataset.view = route.view;
  renderSidebar();
  renderTopbar();
  renderView();
}
function renderSidebar() {
  const taskCount = openTasks().length;
  const jobCount = state.jobs.length;
  const appCount = state.apps.length;
  const active = route.view === 'compare' ? 'jobs' : route.view;
  const nav = (view, icon, label, badge) => `
    <button class="nav-item ${active === view ? 'active' : ''}" data-action="navigate" data-view="${view}">
      <span class="ico">${icon}</span><span>${label}</span>${badge != null ? `<span class="badge">${badge}</span>` : ''}
    </button>`;
  $('#sidebar').innerHTML = `
    <div class="brand"><div class="logo">O</div><div><b>OfferDesk</b><small>用户端 PC 版 · 演示版</small></div></div>
    <div class="nav-label">工作区</div>
    ${nav('today', '☷', '今天', taskCount)}
    ${nav('ledger', '▤', '投递台账', appCount)}
    ${nav('insights', '⌁', '看板')}
    <div class="nav-label">资料</div>
    ${nav('jobs', '▥', '岗位库', jobCount)}
    ${nav('resume', '▭', '我的简历')}
    ${nav('review', '◎', '复盘中心')}
    <div class="nav-sep"></div>
    ${nav('settings', '⚙', '设置')}
    <div class="sidebar-foot">
      <div class="user-card">
        <div class="avatar">${esc(state.user.initial || '陈')}</div>
        <div><b>${esc(state.user.name || '陈同学')}</b><small>${esc(state.user.subtitle || '')}</small></div>
      </div>
      <button class="logout-link" data-action="open-logout">退出登录</button>
    </div>`;
}
function renderTopbar() {
  const meta = VIEW_META[route.view] || VIEW_META.today;
  let title = meta.title;
  let sub = meta.sub;
  let crumb = meta.crumb;
  if (route.view === 'compare') {
    const job = jobById(route.param) || state.jobs.find(item => item.decision === 'UNDECIDED') || state.jobs[0];
    if (job) {
      title = 'JD 与简历对照';
      sub = `${job.company} · ${job.title} · 逐条核对覆盖与硬门槛`;
      crumb = `岗位库 / ${job.company} / ${job.title}`;
    }
  }
  const actions = topbarActions();
  const now = new Date();
  const weekdays = ['周日', '周一', '周二', '周三', '周四', '周五', '周六'];
  const dateLabel = `${now.getMonth() + 1} 月 ${now.getDate()} 日 · ${weekdays[now.getDay()]}`;
  $('#topbar').innerHTML = `
    <div>
      <div class="crumb">${esc(crumb)}</div>
      <h1 class="page-title">${esc(title)}</h1>
      <p class="page-sub">${esc(sub)}</p>
    </div>
    <div class="top-right">
      <div class="top-date">${dateLabel}</div>
      <div class="top-actions">
        <button class="btn secondary icon" data-action="focus-search" title="搜索">⌕</button>
        ${actions}
      </div>
    </div>`;
}
function topbarActions() {
  switch (route.view) {
    case 'today':
      return `<button class="btn" data-action="open-import">＋ 粘贴 JD</button>`;
    case 'ledger':
      return `<button class="btn" data-action="open-import">＋ 添加岗位</button>`;
    case 'insights':
      return `<button class="btn secondary" data-action="export-data">导出数据</button>`;
    case 'jobs':
      return `<button class="btn" data-action="open-import">＋ 导入 JD</button>`;
    case 'compare': {
      let job = jobById(route.param);
      if (!job) job = state.jobs.find(item => item.decision === 'UNDECIDED') || state.jobs[0];
      const app = job ? appForJob(job.id) : null;
      return app
        ? `<button class="btn secondary" data-action="open-app" data-id="${app.id}">查看投递</button>`
        : `<button class="btn" data-action="open-apply" data-id="${job ? job.id : ''}">标记已投</button>`;
    }
    case 'resume':
      return `<button class="btn secondary" data-action="new-version">新建版本</button><button class="btn" data-action="new-resume-item">＋ 新建条目</button>`;
    case 'review':
      return `<button class="btn" data-action="new-review">＋ 录入复盘</button>`;
    case 'settings':
      return `<button class="btn secondary" data-action="export-data">导出数据</button><button class="btn ghost" data-action="open-logout">退出登录</button>`;
    default:
      return '';
  }
}
function renderLogin() {
  $('#app-root').hidden = true;
  const root = $('#login-root');
  root.hidden = false;
  root.innerHTML = `
    <div class="login-card">
      <div class="brand" style="padding:0">
        <div class="logo">O</div>
        <div><b>OfferDesk</b><small style="color:#8a8d88">用户端 PC 版 · 演示版</small></div>
      </div>
      <h1>把投递管顺<br>别再靠记忆</h1>
      <p>岗位、进度、跟进和复盘停在一个地方。演示数据只保存在本机浏览器，退出登录不会清空。</p>
      <div class="login-benefit"><span class="n">01</span><div><b>逐条核对要求</b><small>70% 覆盖 + 30% 硬门槛，分数可复算</small></div><span class="tag">可核对</span></div>
      <div class="login-benefit"><span class="n">02</span><div><b>推进投递状态</b><small>时间线只追加，不覆盖历史</small></div><span class="tag">可追溯</span></div>
      <div class="login-benefit"><span class="n">03</span><div><b>按时跟进</b><small>站内任务优先，不依赖推送</small></div><span class="tag">不漏掉</span></div>
      <div class="login-foot">
        <button class="btn full" data-action="login">进入演示</button>
        <p class="login-note">这是可操作原型，不会连接真实账号，也不会自动投递。</p>
      </div>
    </div>`;
}
function renderView() {
  switch (route.view) {
    case 'today': renderToday(); break;
    case 'ledger': renderLedger(); break;
    case 'insights': renderInsights(); break;
    case 'jobs': renderJobs(); break;
    case 'compare': renderCompare(route.param); break;
    case 'resume': renderResume(); break;
    case 'review': renderReview(); break;
    case 'settings': renderSettings(); break;
    default: renderToday();
  }
}

/* ============================================================
   Views
   ============================================================ */

function emptyHTML(title, text, actionLabel, action) {
  return `<div class="empty"><h3>${esc(title)}</h3><p>${esc(text)}</p>${actionLabel ? `<button class="btn small" data-action="${action}">${esc(actionLabel)}</button>` : ''}</div>`;
}
function taskHTML(task) {
  const category = taskCategory(task);
  const icon = task.type === 'OVERDUE' ? '◷' : task.type === 'DUE' ? '▣' : '✉';
  const label = `${dueLabel(task.dueDate)}${task.dueTime ? ' ' + task.dueTime : ''}`;
  return `<div class="task ${String(task.type).toLowerCase()}" data-action="open-task" data-id="${task.id}" role="button" tabindex="0">
    <span class="task-ico">${icon}</span>
    <span><b>${esc(task.title)}</b><small>${esc(task.detail)}</small></span>
    <span class="task-action">
      <span class="pill ${category === 'overdue' ? 'red' : task.type === 'READY' ? 'blue' : 'orange'}">${esc(label)}</span>
      <button class="btn small secondary" data-action="open-task" data-id="${task.id}">去处理</button>
    </span>
  </div>`;
}
function appMiniHTML(app) {
  const job = jobById(app.jobId);
  if (!job) return '';
  const score = computeScore(job).score;
  return `<button class="app-mini" data-action="open-app" data-id="${app.id}">
    <span class="avatar">${esc(job.company.slice(0, 1))}</span>
    <span style="flex:1;min-width:0"><b>${esc(job.company)} · ${esc(job.title)}</b><small>${esc(job.city)} · ${esc(nextActionForApp(app))}</small></span>
    <span class="score">${score}</span>
    ${statusPill(app.currentStatus, STATUS_CLASS[app.currentStatus])}
  </button>`;
}

function renderToday() {
  const tasks = openTasks();
  const dueTasks = tasks.filter(task => taskCategory(task) !== 'upcoming');
  const upcoming = tasks.filter(task => taskCategory(task) === 'upcoming');
  const overdue = tasks.filter(task => taskCategory(task) === 'overdue').length;
  const active = activeApps();
  const now = new Date();
  const weekdaysEN = ['SUNDAY', 'MONDAY', 'TUESDAY', 'WEDNESDAY', 'THURSDAY', 'FRIDAY', 'SATURDAY'];
  const monthsEN = ['JAN', 'FEB', 'MAR', 'APR', 'MAY', 'JUN', 'JUL', 'AUG', 'SEP', 'OCT', 'NOV', 'DEC'];
  const heroLabel = `${weekdaysEN[now.getDay()]} · ${now.getDate()} ${monthsEN[now.getMonth()]}`;
  const sparkHeights = [14, 22, 18, 30, 26, 38, 34, 42, 30, 46];
  setView(`
    <div class="today-top">
      <div class="hero-dark">
        <div class="between"><span class="label">${heroLabel}</span><span class="pill">${overdue} 件已逾期</span></div>
        <div class="big">${dueTasks.length}</div>
        <div class="sub" style="font-size:12px;color:#fff">${dueTasks.length} 件要做，${overdue} 件已逾期</div>
        <div class="tiny" style="color:#b9bcb8;margin-top:8px">先处理逾期和到期，再打开新的岗位。</div>
      </div>
      <div class="card continuous">
        <div class="crumb">STREAK</div>
        <div class="big-number">38<span>天</span></div>
        <div class="tiny muted">连续记录 · 最近更新 今天 09:41</div>
        <div class="spark">${sparkHeights.map(height => `<i style="height:${height}px"></i>`).join('')}</div>
      </div>
    </div>
    <div class="today-bottom">
      <div class="card roomy">
        <div class="between"><b style="font-size:12px">今天该做什么</b><span class="tiny muted">${dueTasks.length} 件要做 · ${overdue} 件逾期</span></div>
        <div class="task-list" style="margin-top:8px">
          ${dueTasks.length ? dueTasks.map(taskHTML).join('') : emptyHTML('今天没有待办', '新增一个岗位，或者从台账推进已有投递。', '添加岗位', 'open-import')}
          ${upcoming.length ? `<div class="divider"></div><div class="tiny muted" style="margin-bottom:4px">即将到期</div>${upcoming.map(taskHTML).join('')}` : ''}
        </div>
      </div>
      <div>
        <div class="card roomy">
          <div class="between"><b style="font-size:12px">最近投递</b><button class="link" data-action="navigate" data-view="ledger">查看全部</button></div>
          <div style="margin-top:8px">${active.slice(0, 3).map(appMiniHTML).join('') || '<p class="tiny muted">还没有进行中的投递。</p>'}</div>
        </div>
        <div class="card roomy">
          <div class="crumb">QUICK START</div>
          <h3 style="margin:6px 0 6px">粘贴一段 JD</h3>
          <p class="tiny muted">先保存原文，再决定值不值得投。</p>
          <button class="btn full" style="margin-top:12px" data-action="open-import">＋ 粘贴 JD</button>
        </div>
      </div>
    </div>`);
}

function renderLedger() {
  const active = activeApps().length;
  const offers = state.apps.filter(app => ['OFFER', 'ACCEPTED'].includes(app.currentStatus)).length;
  const followups = openTasks().length;
  const tasks = openTasks();
  const overdue = tasks.filter(task => taskCategory(task) === 'overdue').length;
  const railTasks = tasks.slice(0, 3);
  const deadlines = state.jobs
    .filter(job => job.deadline && daysBetween(todayISO(), job.deadline) >= 0)
    .sort((a, b) => String(a.deadline).localeCompare(String(b.deadline)))
    .slice(0, 4);
  const now = new Date();
  const time = `${pad(now.getHours())}:${pad(now.getMinutes())}`;
  setView(`
    <div class="kpi-grid">
      <div class="kpi dark"><div class="label">累计投递</div><div class="value">${state.apps.length}<small>条</small></div><div class="delta">完整闭环 ${state.apps.filter(app => ENDED_STATUS.has(app.currentStatus)).length} 条</div></div>
      <div class="kpi"><div class="label">进行中</div><div class="value">${active}<small>条</small></div><div class="delta">${state.apps.length ? percent(active / state.apps.length) : '0%'} 尚未结束</div></div>
      <div class="kpi"><div class="label">Offer</div><div class="value">${offers}<small>个</small></div><div class="delta">${offers ? '可进入 Offer 决策' : '继续积累面试'}</div></div>
      <div class="kpi"><div class="label">待跟进</div><div class="value">${followups}<small>件</small></div><div class="delta warn">来自任务中心</div></div>
    </div>
    <div class="ledger-layout" style="margin-top:12px">
      <div>
        <div class="section-head" style="margin-top:0"><b>全部投递</b><span>${state.apps.length} 条记录 · 匹配分按 70/30 规则实时计算</span></div>
        <div class="row" style="margin-bottom:10px;flex-wrap:wrap">
          <div class="search" style="flex:1"><span class="ico">⌕</span><input id="page-search" data-search="ledger" placeholder="搜公司、岗位或备注" value="${esc(ledgerQuery)}"></div>
          <div class="segmented" id="ledger-tabs">
            ${['ALL', 'ACTIVE', 'ENDED'].map(key => `<button class="segment ${ledgerFilter === key ? 'active' : ''}" data-action="set-ledger-filter" data-filter="${key}">${key === 'ALL' ? '全部' : key === 'ACTIVE' ? '进行中' : '已结束'}</button>`).join('')}
          </div>
        </div>
        <div id="ledger-table">${ledgerTableHTML()}</div>
      </div>
      <div>
        <div class="rail-dark">
          <div class="between"><span class="crumb">TODAY · ${time}</span><span class="pill">${tasks.length} 件</span></div>
          <div class="big">${tasks.length}</div>
          <div class="tiny" style="color:#b9bcb8">${overdue} 件已逾期</div>
          ${railTasks.map(task => `<div class="task-row" data-action="open-task" data-id="${task.id}" role="button" tabindex="0">
            <span style="color:var(--lime);font-size:12px">${task.type === 'OVERDUE' ? '◷' : task.type === 'DUE' ? '▣' : '✉'}</span>
            <div style="flex:1;min-width:0"><b>${esc(task.title)}</b><small>${esc(task.detail)}</small></div>
          </div>`).join('') || '<p class="tiny" style="color:#8f918c;margin:10px 0 0">今天没有待办。</p>'}
          <button class="btn" data-action="${railTasks.length ? 'open-task' : 'open-import'}" data-id="${railTasks.length ? railTasks[0].id : ''}">开始处理</button>
        </div>
        <div class="card rail-card">
          <div class="between"><b style="font-size:12px">即将截止</b><span class="tiny muted">按日期</span></div>
          <div style="margin-top:8px">
            ${deadlines.map(job => `<div class="rail-deadline"><div><b>${esc(job.company)}</b><small>${esc(job.title)} · ${fmtShort(job.deadline)}</small></div><span class="tag">${daysBetween(todayISO(), job.deadline)} 天后</span></div>`).join('') || '<p class="tiny muted">没有临近截止的岗位。</p>'}
          </div>
        </div>
      </div>
    </div>`);
}
function ledgerRows() {
  let rows = state.apps.map(app => ({ app, job: jobById(app.jobId) })).filter(item => item.job);
  if (ledgerFilter === 'ACTIVE') rows = rows.filter(item => !ENDED_STATUS.has(item.app.currentStatus));
  if (ledgerFilter === 'ENDED') rows = rows.filter(item => ENDED_STATUS.has(item.app.currentStatus));
  const query = ledgerQuery.trim().toLowerCase();
  if (query) {
    rows = rows.filter(item => `${item.job.company} ${item.job.title} ${item.job.city} ${item.app.note} ${STATUS_LABEL[item.app.currentStatus] || ''}`.toLowerCase().includes(query));
  }
  return rows.sort((a, b) => String(b.app.appliedAt).localeCompare(String(a.app.appliedAt)));
}
function ledgerTableHTML() {
  const rows = ledgerRows();
  const total = rows.length;
  const maxPage = Math.max(0, Math.ceil(total / PAGE_SIZE) - 1);
  ledgerPage = Math.min(ledgerPage, maxPage);
  const start = ledgerPage * PAGE_SIZE;
  const pageRows = rows.slice(start, start + PAGE_SIZE);
  if (!total) {
    return `<div class="table-wrap">${emptyHTML('还没有投递记录', '先打开一个岗位，确认匹配报告后再记录投递。', '添加岗位', 'open-import')}</div>`;
  }
  const body = pageRows.map(({ app, job }) => {
    const score = computeScore(job).score;
    return `<tr data-action="open-app" data-id="${app.id}">
      <td><div class="co"><span class="mark">${esc(job.company.slice(0, 1))}</span><span><b>${esc(job.company)}</b><small>${esc(job.title)} · ${esc(job.city)}</small></span></div></td>
      <td>${statusPill(app.currentStatus, STATUS_CLASS[app.currentStatus])}</td>
      <td><span class="score ${scoreClass(score)}">${score}</span></td>
      <td class="num tiny muted">${fmtShort(app.appliedAt)}</td>
      <td class="tiny">${esc(nextActionForApp(app))}</td>
      <td><div class="row-actions"><button class="link" data-action="open-app" data-id="${app.id}">详情</button><button class="link" data-action="open-app" data-id="${app.id}">${esc(nextActionForApp(app))}</button></div></td>
    </tr>`;
  }).join('');
  return `<div class="table-wrap">
    <table class="table">
      <thead><tr><th>公司 / 岗位</th><th>状态</th><th>匹配</th><th>投递</th><th>下一步</th><th style="text-align:right">操作</th></tr></thead>
      <tbody>${body}</tbody>
    </table>
    <div class="pager">
      <span>显示 ${start + 1}–${Math.min(start + PAGE_SIZE, total)} / 共 ${total} 条 · 匹配分 = 70% 覆盖 + 30% 门槛</span>
      <span class="row">
        <button class="btn small secondary" data-action="ledger-page" data-page="${ledgerPage - 1}" ${ledgerPage <= 0 ? 'disabled' : ''}>上一页</button>
        <button class="btn small secondary" data-action="ledger-page" data-page="${ledgerPage + 1}" ${ledgerPage >= maxPage ? 'disabled' : ''}>下一页</button>
      </span>
    </div>
  </div>`;
}
function renderLedgerTable() {
  const box = $('#ledger-table');
  if (box) box.innerHTML = ledgerTableHTML();
}

function maxStageIndex(app) {
  let max = -1;
  (app.events || []).forEach(event => {
    const index = STAGE_ORDER.indexOf(event.to);
    if (index > max) max = index;
  });
  return max;
}
function familyConclusion(n) {
  if (n < 10) return '样本不足，不下结论';
  if (n < 20) return '初步信号';
  if (n < 30) return '同口径可对比';
  return '可生成策略建议';
}
function renderInsights() {
  const cutoff = insightsRange >= 9999 ? null : addDaysISO(-insightsRange);
  const scoped = state.apps.filter(app => !cutoff || app.appliedAt >= cutoff);
  const counts = STAGE_ORDER.map((stage, index) => scoped.filter(app => maxStageIndex(app) >= index).length);
  const n = scoped.length;
  const responded = scoped.filter(app => maxStageIndex(app) >= 1).length;
  const [low, high] = wilson(responded, n);
  const ended = scoped.filter(app => ENDED_STATUS.has(app.currentStatus) || daysBetween(app.appliedAt, todayISO()) >= 21).length;
  const maxCount = Math.max(1, ...state.analytics.keywordGaps.map(item => item.count));
  setView(`
    <div class="between" style="margin-bottom:14px;flex-wrap:wrap;gap:10px">
      <span class="tiny muted">样本 ${n} · 已结束观察 ${ended} · 进行中 ${Math.max(0, n - ended)} 不计入回复率分母</span>
      <div class="segmented">
        ${[[7, '7 天'], [30, '30 天'], [9999, '全程']].map(([range, label]) => `<button class="segment ${insightsRange === range ? 'active' : ''}" data-action="set-range" data-range="${range}">${label}</button>`).join('')}
      </div>
    </div>
    <div class="insight-grid">
      <div class="card roomy">
        <div class="between"><b style="font-size:12px">投递漏斗</b><span class="tiny muted">按事件“曾经到达”计算</span></div>
        <div class="row" style="justify-content:space-between;align-items:end;margin-top:12px">
          <div><div class="tiny muted">已完成投递</div><div style="font-family:Georgia,serif;font-size:42px;line-height:1;letter-spacing:-.04em">${n}</div></div>
          <div class="tiny muted" style="text-align:right">已结束观察 ${ended}<br>在途 ${Math.max(0, n - ended)}</div>
        </div>
        <div style="margin-top:14px">
          ${STAGE_ORDER.map((stage, index) => `<div class="funnel-row"><span>${STATUS_LABEL[stage]}</span><div class="funnel-bar"><i class="${index === 0 ? 'lime' : index < 3 ? '' : 'muted'}" style="width:${n ? Math.max(2, counts[index] / n * 100) : 0}%"></i></div><b>${counts[index]}</b></div>`).join('')}
        </div>
        <p class="tiny muted" style="margin-top:12px">漏斗按 application_event 中曾经到达的最高层级计算，不按当前状态倒推。</p>
      </div>
      <div class="card roomy">
        <div class="between"><b style="font-size:12px">转化概览</b><span class="tiny muted">Wilson 95%</span></div>
        <div style="display:flex;align-items:end;gap:18px;margin-top:14px">
          <div style="font-family:Georgia,serif;font-size:48px;line-height:1">${n ? percent(responded / n) : '—'}</div>
          <div class="tiny muted" style="padding-bottom:5px">有查看或更深入进展<br>${responded} / ${n} · 区间 ${n ? percent(low) : '—'}–${n ? percent(high) : '—'}</div>
        </div>
        <div class="divider"></div>
        <div class="between"><span class="tiny muted">平均响应时长</span><b style="font-size:12px">3.2 天</b></div>
        <div class="between" style="margin-top:8px"><span class="tiny muted">进入面试</span><b style="font-size:12px">${counts[3]} / ${n}</b></div>
        <div class="between" style="margin-top:8px"><span class="tiny muted">Offer</span><b style="font-size:12px">${counts[6]} / ${n}</b></div>
        <p class="tiny muted" style="margin-top:12px">样本不足时只显示绝对数和区间，不给“优先投/不要投”的结论。</p>
      </div>
      <div class="card roomy">
        <div class="between"><b style="font-size:12px">缺口高频词</b><span class="tiny muted">来自 ${n} 份报告</span></div>
        <div style="margin-top:12px">
          ${state.analytics.keywordGaps.map(item => `<div class="funnel-row"><span>${esc(item.label)}</span><div class="funnel-bar"><i class="lime" style="width:${Math.max(3, item.count / maxCount * 100)}%"></i></div><b>${item.count}</b></div>`).join('')}
        </div>
        <p class="tiny muted" style="margin-top:12px">高频缺口：先补它出现在你真正想投的岗位里最多的那一项。</p>
      </div>
      <div class="card roomy">
        <div class="between"><b style="font-size:12px">岗位族对比</b><span class="tiny muted">n≥20 才可比较</span></div>
        <div style="margin-top:10px">
          <div class="family-row tiny muted" style="font-weight:700;border-top:0"><span>岗位族</span><span>投递</span><span>面试</span><span>转化率</span><span>95% 区间</span><span>结论</span></div>
          ${state.analytics.familyStats.map(item => {
            const rate = item.applied ? item.interviewed / item.applied : 0;
            const [lo, hi] = wilson(item.interviewed, item.applied);
            return `<div class="family-row"><b>${esc(item.family)}</b><span>${item.applied}</span><span>${item.interviewed}</span><span>${percent(rate)}</span><span class="range-out">${percent(lo)}–${percent(hi)}</span><span class="tiny ${item.applied < 10 ? 'muted' : ''}">${esc(familyConclusion(item.applied))}</span></div>`;
          }).join('')}
        </div>
        <p class="tiny muted" style="margin-top:12px">样本不足时允许合并到父类，不为了凑样本改变历史归类。</p>
      </div>
    </div>
    <div class="insight-footer"><span>中间件 9 家、数据开发 7 家，样本不足以区分 11% 与 25% 的差距，暂不排名。</span><b>WILSON 95% · n≥20 才可比较</b></div>
    <div class="helper-box" style="margin-top:12px"><b>i</b><span>看板使用演示样本；所有比率同时显示 k/n、观察窗口和 Wilson 95% 区间，不把观察写成个体推荐结论。</span></div>`);
}

function renderJobs() {
  const total = state.jobs.length;
  const undecided = state.jobs.filter(job => !appForJob(job.id) && job.decision === 'UNDECIDED').length;
  const applied = state.apps.length;
  const archived = state.jobs.filter(job => job.decision === 'ABANDONED').length;
  setView(`
    <div class="kpi-grid">
      <div class="kpi"><div class="label">岗位总数</div><div class="value">${total}<small>个</small></div><div class="delta">本周新增 ${state.jobs.filter(job => daysBetween(job.updatedAt, todayISO()) <= 7 && daysBetween(job.updatedAt, todayISO()) >= 0).length} 个</div></div>
      <div class="kpi"><div class="label">待评估</div><div class="value">${undecided}<small>个</small></div><div class="delta">${undecided ? '等待投/暂存/放弃' : '没有待决策岗位'}</div></div>
      <div class="kpi"><div class="label">已投</div><div class="value">${applied}<small>个</small></div><div class="delta">转化来自投递台账</div></div>
      <div class="kpi"><div class="label">已归档</div><div class="value">${archived}<small>个</small></div><div class="delta">放弃或过期</div></div>
    </div>
    <div class="section-head"><b>岗位库</b><span>打开一个岗位，重新核对要求与证据</span></div>
    <div class="row" style="margin-bottom:10px;flex-wrap:wrap">
      <div class="search" style="flex:1"><span class="ico">⌕</span><input id="page-search" data-search="jobs" placeholder="搜公司、岗位或技能关键词" value="${esc(jobsQuery)}"></div>
      <div class="segmented" id="jobs-tabs">
        ${[['ALL', '全部'], ['UNDECIDED', '待评估'], ['APPLIED', '已投'], ['ARCHIVED', '已归档']].map(([key, label]) => `<button class="segment ${jobsFilter === key ? 'active' : ''}" data-action="set-jobs-filter" data-filter="${key}">${label}</button>`).join('')}
      </div>
    </div>
    <div id="jobs-table">${jobsTableHTML()}</div>`);
}
function jobsRows() {
  let rows = state.jobs.slice();
  if (jobsFilter === 'UNDECIDED') rows = rows.filter(job => !appForJob(job.id) && job.decision === 'UNDECIDED');
  if (jobsFilter === 'APPLIED') rows = rows.filter(job => appForJob(job.id) || job.decision === 'APPLIED');
  if (jobsFilter === 'ARCHIVED') rows = rows.filter(job => job.decision === 'ABANDONED');
  const query = jobsQuery.trim().toLowerCase();
  if (query) rows = rows.filter(job => `${job.company} ${job.title} ${job.city} ${(job.requirements || []).map(req => req.tag).join(' ')}`.toLowerCase().includes(query));
  return rows.sort((a, b) => computeScore(b).score - computeScore(a).score);
}
function jobsTableHTML() {
  const rows = jobsRows();
  if (!rows.length) return `<div class="table-wrap">${emptyHTML('没有符合条件的岗位', '换个筛选条件，或者导入一段新的 JD。', '导入 JD', 'open-import')}</div>`;
  const body = rows.map(job => {
    const score = computeScore(job).score;
    const status = statusForJob(job);
    return `<tr data-action="open-compare" data-id="${job.id}">
      <td><div class="co"><span class="mark">${esc(job.company.slice(0, 1))}</span><span><b>${esc(job.company)}</b><small>${esc(job.title)} · ${esc(job.family || '未分类')}</small></span></div></td>
      <td class="tiny muted">${esc(job.city)}</td>
      <td class="tiny">${esc(job.salary)}</td>
      <td><span class="score ${scoreClass(score)}">${score}</span></td>
      <td>${status.app ? statusPill(status.app.currentStatus, status.cls) : decisionPill(job.decision)}</td>
      <td class="tiny muted">${esc(job.source)}</td>
      <td class="tiny muted">${fmtShort(job.updatedAt)}</td>
      <td><div class="row-actions"><button class="link" data-action="open-compare" data-id="${job.id}">打开</button></div></td>
    </tr>`;
  }).join('');
  return `<div class="table-wrap"><table class="table">
    <thead><tr><th>公司 / 岗位</th><th>城市</th><th>薪资</th><th>匹配</th><th>状态</th><th>来源</th><th>更新</th><th style="text-align:right">操作</th></tr></thead>
    <tbody>${body}</tbody>
  </table><div class="pager"><span>显示 ${rows.length} / ${rows.length} 条 · 同一岗位多渠道导入会自动判重</span><span class="tiny muted">匹配分 = 70% 覆盖 + 30% 门槛</span></div></div>`;
}
function renderJobsTable() {
  const box = $('#jobs-table');
  if (box) box.innerHTML = jobsTableHTML();
}

function capNote(score) {
  if (score.cap === 60) return `<div class="notice" style="margin-top:10px">存在“不满足”的硬门槛，总分封顶 60。报告会优先说明原因，不用总分掩盖。</div>`;
  if (score.cap === 75) return `<div class="notice" style="margin-top:10px">至少一项硬门槛“接近”，且没有不满足，总分封顶 75。</div>`;
  return `<div class="helper-box" style="margin-top:10px"><b>✓</b><span>所有适用硬门槛均满足，总分不封顶。历史面试率只作为策略信号展示，不并入匹配分。</span></div>`;
}
function renderCompare(jobId) {
  let job = jobById(jobId);
  if (!job) job = state.jobs.find(item => item.decision === 'UNDECIDED') || state.jobs[0];
  if (!job) {
    setView(emptyHTML('还没有岗位', '先导入一段 JD，再来看逐条匹配。', '导入 JD', 'open-import'));
    return;
  }
  const score = computeScore(job);
  const app = appForJob(job.id);
  const status = statusForJob(job);
  const reqs = job.requirements || [];
  const gaps = reqs.filter(req => req.coverage !== 'FULL').sort((a, b) => b.weight - a.weight).slice(0, 4);
  const evidenceItems = state.resume.items.filter(item => item.usedIn > 0).slice(0, 3);
  const version = state.resume.versions.find(item => item.id === state.resume.currentVersionId) || {};
  const mustCount = reqs.filter(req => req.kind === '必须').length;
  const niceCount = reqs.filter(req => req.kind === '加分').length;
  const conclusion = app ? `已投 · ${STATUS_LABEL[app.currentStatus]}` : (score.score >= 70 ? '可投' : '先补强');
  const reqRows = reqs.map(req => {
    const coverageOptions = ['FULL', 'PARTIAL', 'MISSING'].map(key => `<option value="${key}" ${req.coverage === key ? 'selected' : ''}>${COVERAGE_LABEL[key]}</option>`).join('');
    const gateOptions = req.gateState ? ['PASS', 'CLOSE', 'FAIL'].map(key => `<option value="${key}" ${req.gateState === key ? 'selected' : ''}>${GATE_LABEL[key]}</option>`).join('') : '';
    const icon = req.coverage === 'FULL' ? '✓' : req.coverage === 'MISSING' ? '×' : '!';
    return `<div class="req-row">
      <div class="req-icon ${COVERAGE_CLASS[req.coverage]}">${icon}</div>
      <div>
        <div class="req-title">${esc(req.text)}</div>
        <div class="req-evidence">${esc(req.evidence)}</div>
        <div style="margin-top:6px"><span class="tag">${esc(req.tag)}</span><span class="tag">${esc(req.kind)}</span>${req.gateState ? `<span class="tag hot">硬门槛</span>` : ''}</div>
      </div>
      <div class="req-meta">${esc(req.kind)}<br>权重 ${req.weight}</div>
      <div class="req-meta">置信<br>${Math.round((req.confidence || 0) * 100)}%</div>
      <div>
        <select class="req-select" data-change="coverage" data-job="${job.id}" data-req="${req.id}" aria-label="覆盖判定">${coverageOptions}</select>
        ${req.gateState ? `<select class="req-select" data-change="gate" data-job="${job.id}" data-req="${req.id}" style="margin-top:5px" aria-label="硬门槛判定">${gateOptions}</select>` : ''}
      </div>
      <div><span class="pill ${COVERAGE_CLASS[req.coverage]}">${COVERAGE_LABEL[req.coverage]}</span>${req.gateState ? `<span class="pill ${GATE_CLASS[req.gateState]}" style="margin-top:4px;display:inline-flex">${GATE_LABEL[req.gateState]}</span>` : ''}</div>
    </div>`;
  }).join('');
  setView(`
    <div class="compare-top">
      <div class="score-card-dark">
        <div class="between"><span class="crumb" style="color:#8f918c">综合匹配</span><span style="font-size:10px;color:#b9bcb8">70% 覆盖 + 30% 门槛</span></div>
        <div class="score-big">${score.score}</div>
        <div class="tiny" style="color:#b9bcb8">覆盖 ${Math.round(score.coverage * 100)}% · 门槛 ${Math.round(score.gateScore * 100)}%</div>
        <div class="meter-row" style="grid-template-columns:46px 1fr 30px;color:#b9bcb8;margin-top:12px"><span>覆盖</span><div class="meter" style="background:#343537"><i style="width:${Math.max(0, Math.min(100, score.coverage * 100))}%;background:var(--lime)"></i></div><b>${Math.round(score.coverage * 100)}</b></div>
        <div class="meter-row" style="grid-template-columns:46px 1fr 30px;color:#b9bcb8"><span>门槛</span><div class="meter" style="background:#343537"><i style="width:${Math.max(0, Math.min(100, score.gateScore * 100))}%;background:var(--lime)"></i></div><b>${Math.round(score.gateScore * 100)}</b></div>
        <p class="tiny" style="color:#8f918c;margin-top:8px">覆盖 ${score.points.toFixed(1)} / ${score.weightSum} · 门槛 ${score.gateScore.toFixed(3)} · 原始分 ${score.raw}${score.cap ? ` · 封顶 ${score.cap}` : ''}</p>
        ${score.cap ? `<div style="margin-top:9px;background:rgba(255,179,173,.12);color:#ffb3ad;border-radius:8px;padding:8px 10px;font-size:10px">${score.cap === 60 ? '存在不满足的硬门槛，总分封顶 60' : '至少一项接近门槛，总分封顶 75'}</div>` : `<div class="tiny" style="color:#c7dc5a;margin-top:9px">所有适用硬门槛均满足，不封顶</div>`}
      </div>
      <div class="compare-kpis">
        <div class="compare-kpi"><div class="label">要求</div><div class="value">${reqs.length}</div><div class="tiny muted">必须 ${mustCount} · 加分 ${niceCount}</div></div>
        <div class="compare-kpi"><div class="label">简历版本</div><div class="value small">${esc(version.name || '默认版')}</div><div class="tiny muted">${esc(version.createdAt || '')} 更新 · ${esc(version.optimizedFor || '通用')}</div></div>
        <div class="compare-kpi"><div class="label">结论</div><div class="value small">${esc(conclusion)}</div><div class="tiny muted">${score.cap ? `门槛封顶 ${score.cap}` : '门槛未触发封顶'}</div></div>
      </div>
    </div>
    <div class="compare-grid" style="margin-top:12px">
      <div>
        <div class="req-list">
          <div class="between" style="padding:14px 0 4px"><b style="font-size:12.5px">要求项 · ${reqs.length}</b><span class="tiny muted">改判定，分数实时重算</span></div>
          ${reqRows || '<p class="tiny muted">还没有识别到要求项。</p>'}
        </div>
        <div class="card roomy" style="margin-top:12px">
          <div class="between"><b style="font-size:12px">缺口 · ${gaps.length} 项</b><span class="tiny muted">按权重排序</span></div>
          <div style="margin-top:8px">
            ${gaps.map((req, index) => `<div class="gap-item"><span class="num">${pad(index + 1)}</span><div><b>${esc(req.tag || req.text)}</b><p>${esc(req.evidence)} · ${COVERAGE_LABEL[req.coverage]} / 权重 ${req.weight}</p></div></div>`).join('') || '<p class="tiny muted">当前要求全部覆盖，没有明显缺口。</p>'}
          </div>
        </div>
      </div>
      <div>
        <div class="card roomy">
          <div class="between"><b style="font-size:12px">我的简历 · 命中的条目</b><span class="source-badge">${esc(state.resume.fileName)}</span></div>
          <p class="tiny muted" style="margin-top:8px">当前版本：${esc(version.name || '默认版')} · 匹配引用 ${state.resume.items.filter(item => item.usedIn > 0).length} 条证据</p>
          <div style="margin-top:12px">
            ${evidenceItems.map(item => `<div style="padding:10px 0;border-top:1px solid var(--line-2)"><b style="font-size:11.5px">${esc(item.title)}</b><div class="tiny muted" style="margin-top:4px">${esc(item.evidence)}</div><div style="margin-top:6px">${item.tags.slice(0, 4).map(tag => `<span class="tag">${esc(tag)}</span>`).join('')}</div></div>`).join('') || '<p class="tiny muted">还没有可引用的简历条目。</p>'}
          </div>
          <button class="btn secondary full" style="margin-top:12px" data-action="navigate" data-view="resume">管理简历证据</button>
          <p class="tiny muted" style="margin-top:10px">判定不确定时一律降为部分覆盖，不放大没有证据的结论。</p>
        </div>
        <div class="card roomy next-card" style="margin-top:12px">
          <div class="between"><b style="font-size:12px">下一步</b><span class="tiny muted">${esc(nextActionForApp(app))}</span></div>
          <p class="tiny muted" style="margin:6px 0 0">标记已投会创建投递记录和 7 天跟进任务，不会自动替你投递。</p>
          <div class="stack" style="margin-top:12px">
            ${app ? `<button class="btn full" data-action="open-app" data-id="${app.id}">查看投递与时间线</button><button class="btn secondary full" data-action="open-followup" data-id="${app.id}">记录一次跟进</button>` : `<button class="btn full" data-action="open-apply" data-id="${job.id}">标记已投</button><button class="btn secondary full" data-action="stash-job" data-id="${job.id}">暂存</button>`}
            <button class="btn ghost full" data-action="recalc" data-id="${job.id}">重新生成</button>
          </div>
        </div>
      </div>
    </div>`);
}

function renderResume() {
  const items = state.resume.items;
  if (!selectedResumeItemId || !items.some(item => item.id === selectedResumeItemId)) selectedResumeItemId = items[0] ? items[0].id : null;
  const tags = new Set(items.flatMap(item => item.tags || []));
  const used = items.reduce((sum, item) => sum + (item.usedIn || 0), 0);
  const unused = items.filter(item => !item.usedIn).length;
  if (resumeTab === 'versions') {
    const versions = state.resume.versions || [];
    setView(`
      <div class="kpi-grid">
        <div class="kpi"><div class="label">简历条目</div><div class="value">${items.length}<small>条</small></div><div class="delta">项目 ${items.filter(i => i.category === '项目').length} · 实习 ${items.filter(i => i.category === '实习').length} · 技能 ${items.filter(i => i.category === '技能').length}</div></div>
        <div class="kpi"><div class="label">技能标签</div><div class="value">${tags.size}<small>个</small></div><div class="delta">已归一化</div></div>
        <div class="kpi"><div class="label">被引用</div><div class="value">${used}<small>次</small></div><div class="delta">来自匹配报告</div></div>
        <div class="kpi"><div class="label">写了没用</div><div class="value">${unused}<small>条</small></div><div class="delta">可在版本中取舍</div></div>
      </div>
      <div class="between" style="margin:16px 0 10px;flex-wrap:wrap;gap:10px">
        <div class="segmented"><button class="segment" data-action="set-resume-tab" data-tab="items">简历条目</button><button class="segment active" data-action="set-resume-tab" data-tab="versions">版本</button></div>
        <button class="btn" data-action="new-version">＋ 新建版本</button>
      </div>
      <div class="card roomy">
        <div class="between"><b style="font-size:12px">简历版本 · ${versions.length}</b><span class="tiny muted">原版不会被覆盖</span></div>
        <div style="margin-top:10px">
          ${versions.map(version => `<div class="version-row"><span class="version-icon">${version.isDefault ? '✓' : 'v'}</span><div><b>${esc(version.name)}</b><small>${esc(version.createdAt)} · ${esc(version.optimizedFor || '通用')}${version.isDefault ? ' · 默认版本' : ''}</small></div><div class="row"><span class="pill ${version.isDefault ? 'green' : 'neutral'}">${version.isDefault ? '当前' : '历史'}</span>${version.isDefault ? '' : `<button class="btn small secondary" data-action="set-default-version" data-id="${version.id}">设为默认</button>`}</div></div>`).join('') || '<p class="tiny muted">还没有版本，导入简历后会生成通用版。</p>'}
        </div>
      </div>`);
    return;
  }
  const selected = items.find(item => item.id === selectedResumeItemId) || items[0];
  const query = resumeQuery.trim().toLowerCase();
  const visibleItems = query
    ? items.filter(item => `${item.title} ${item.category} ${(item.tags || []).join(' ')} ${item.evidence}`.toLowerCase().includes(query))
    : items;
  const list = visibleItems.map(item => `<button class="resume-item ${selected && item.id === selected.id ? 'active' : ''}" data-action="select-resume-item" data-id="${item.id}"><b>${esc(item.title)}</b><small>${esc(item.category)} · 被 ${item.usedIn || 0} 份 JD 引用</small><div style="margin-top:6px">${(item.tags || []).slice(0, 3).map(tag => `<span class="tag">${esc(tag)}</span>`).join('')}</div></button>`).join('');
  setView(`
    <div class="kpi-grid">
      <div class="kpi"><div class="label">简历条目</div><div class="value">${items.length}<small>条</small></div><div class="delta">项目 ${items.filter(i => i.category === '项目').length} · 实习 ${items.filter(i => i.category === '实习').length} · 技能 ${items.filter(i => i.category === '技能').length}</div></div>
      <div class="kpi"><div class="label">技能标签</div><div class="value">${tags.size}<small>个</small></div><div class="delta">已归一化</div></div>
      <div class="kpi"><div class="label">被引用</div><div class="value">${used}<small>次</small></div><div class="delta">来自匹配报告</div></div>
      <div class="kpi"><div class="label">写了没用</div><div class="value">${unused}<small>条</small></div><div class="delta">可在版本中取舍</div></div>
    </div>
    <div class="between" style="margin:16px 0 10px;flex-wrap:wrap;gap:10px">
      <div class="segmented"><button class="segment active" data-action="set-resume-tab" data-tab="items">简历条目</button><button class="segment" data-action="set-resume-tab" data-tab="versions">版本</button></div>
      <button class="btn" data-action="new-resume-item">＋ 新建条目</button>
    </div>
    <div class="resume-grid">
      <div class="resume-list">
        <div class="search" style="min-width:0;margin-bottom:8px"><span class="ico">⌕</span><input data-search="resume" placeholder="搜条目" value="${esc(resumeQuery)}" aria-label="搜索简历条目"></div>
        ${list || '<p class="tiny muted" style="padding:10px">没有匹配的条目。</p>'}
      </div>
      <div class="resume-detail">
        ${selected ? `<div class="between"><span class="tag hot">${esc(selected.category)}</span><span class="tiny muted">被 ${selected.usedIn || 0} 份 JD 引用</span></div><h2>${esc(selected.title)}</h2><div style="margin-top:8px">${(selected.tags || []).map(tag => `<span class="tag">${esc(tag)}</span>`).join('')}</div><div class="evidence">${esc(selected.evidence)}</div><div class="divider"></div><div class="row"><button class="btn small" data-action="edit-resume-item" data-id="${selected.id}">编辑</button><button class="btn small secondary" data-action="delete-resume-item" data-id="${selected.id}">删除</button></div>` : emptyHTML('还没有简历条目', '先写一条可核对的经历或技能。', '新建条目', 'new-resume-item')}
      </div>
    </div>`);
}

function renderReview() {
  const high = state.reviews.filter(review => review.status === 'HIGH').length;
  const done = state.practice.filter(item => item.done).length;
  const total = state.practice.length;
  setView(`
    <div class="kpi-grid">
      <div class="kpi dark"><div class="label">复盘次数</div><div class="value">${state.reviews.length}<small>场</small></div><div class="delta">覆盖 ${new Set(state.reviews.flatMap(r => r.companies || [])).size} 家公司</div></div>
      <div class="kpi"><div class="label">高频问题</div><div class="value">${high}<small>个</small></div><div class="delta">出现 ≥ 3 次</div></div>
      <div class="kpi"><div class="label">答题点</div><div class="value">${total}<small>条</small></div><div class="delta">准备清单</div></div>
      <div class="kpi"><div class="label">本周完成</div><div class="value">${done} / ${total}</div><div class="delta">${percent(total ? done / total : 0)} 已完成</div></div>
    </div>
    <div class="review-grid" style="margin-top:14px">
      <div class="table-wrap">
        <div class="between" style="padding:14px 16px;border-bottom:1px solid var(--line-2)"><b style="font-size:12px">复盘与个人题库</b><span class="tiny muted">按最近一次出现排序</span></div>
        <div style="padding:0 16px">
          <div class="review-row tiny muted" style="font-weight:700"><span>问题</span><span>出现</span><span>我的得分</span><span>最近一次</span><span>状态</span></div>
          ${state.reviews.slice().sort((a, b) => String(b.lastSeen).localeCompare(String(a.lastSeen))).map(review => `<div class="review-row" data-action="open-review" data-id="${review.id}" style="cursor:pointer"><span><b style="font-size:11.5px">${esc(review.question)}</b><div class="tiny muted" style="margin-top:3px">${esc(review.issue)}</div></span><span>${(review.companies || []).length} 家</span><span><b>${review.selfScore}</b>/5</span><span class="tiny muted">${fmtShort(review.lastSeen)}</span><span><span class="pill ${REVIEW_CLASS[review.status]}">${REVIEW_STATUS[review.status]}</span></span></div>`).join('')}
        </div>
      </div>
      <div class="card roomy">
        <div class="between"><b style="font-size:12px">准备清单</b><span class="tiny muted">${done} / ${total}</span></div>
        <div style="margin-top:10px">
          ${state.practice.map(item => `<label class="practice"><input type="checkbox" ${item.done ? 'checked' : ''} data-change="toggle-practice" data-id="${item.id}"><span style="${item.done ? 'text-decoration:line-through;color:var(--muted)' : ''}">${esc(item.text)}</span></label>`).join('')}
        </div>
        <button class="btn full" style="margin-top:12px" data-action="generate-practice">生成练习清单</button>
        <div class="helper-box" style="margin-top:10px"><b>i</b><span>得分是复盘时的自评（1–5），不是模型打分。</span></div>
      </div>
    </div>`);
}

function renderSettings() {
  const reminders = state.settings.reminders;
  const external = state.settings.externalParse;
  setView(`
    <div class="settings-top">
      <div class="card roomy">
        <div class="between"><div><div class="crumb">SCORING</div><h2 style="font-size:26px;margin:6px 0 0;letter-spacing:-.03em">评分规则</h2></div><span class="pill lime">固定规则</span></div>
        <div class="scoring-grid" style="margin-top:14px">
          <div class="scoring-block"><div class="n">70%</div><div class="t">要求覆盖</div><p class="tiny muted" style="margin:8px 0 0">Σ(权重 × 覆盖系数) / Σ权重。必须项权重 3，加分项 1；覆盖 1 / 部分 0.5 / 缺失 0。</p></div>
          <div class="scoring-block"><div class="n">30%</div><div class="t">硬门槛</div><p class="tiny muted" style="margin:8px 0 0">满足 1 / 接近 0.5 / 不满足 0。至少一项接近封顶 75；任一不满足封顶 60。</p></div>
        </div>
        <p class="tiny muted" style="margin-top:12px">历史面试率只作为策略信号展示，不并入岗位匹配分。关键词命中不再单独占 20%，避免重复计分。</p>
      </div>
      <div class="card roomy">
        <div class="between"><b style="font-size:12px">提醒规则</b><span class="pill neutral">站内优先</span></div>
        <div style="margin-top:8px">
          ${[['silent7d', '已投 7 天无变化', '自动放进今天，不连续推送'], ['interview3d', '面试前 3 天', '提醒准备项目证据和反问问题'], ['deadline24h', '截止前 24 小时', '仅提醒关键截止'], ['dailyLimit', '每日提醒上限 2 条', '超出时顺延，站内任务始终保留']].map(([key, title, desc]) => `<div class="settings-row"><div><b>${title}</b><small>${desc}</small></div><button class="switch ${reminders[key] ? 'on' : ''}" data-action="toggle-setting" data-key="${key}" aria-label="${title}"></button></div>`).join('')}
        </div>
      </div>
    </div>
    <div class="card roomy" style="margin-top:12px">
      <div class="between"><b style="font-size:12px">数据与隐私</b><span class="tiny muted">不共享 · 不用于训练</span></div>
      <div class="data-grid">
        <button class="data-tile" data-action="export-data">
          <div class="tile-top"><b>导出我的数据</b><span>↓</span></div>
          <small>JSON / Excel，包含岗位、投递、任务、复盘和能力证据</small>
        </button>
        <div class="data-tile">
          <div class="tile-top"><b>外部模型解析</b><button class="switch ${external ? 'on' : ''}" data-action="toggle-setting" data-key="externalParse" aria-label="外部模型解析"></button></div>
          <small>关闭后只使用本地规则，不发送 JD / 简历原文</small>
        </div>
        <button class="data-tile danger" data-action="open-delete">
          <div class="tile-top"><b>删除账号</b><span>↗</span></div>
          <small>进入 7 天冷静期，期间可撤销，也可继续导出</small>
        </button>
      </div>
      <div style="margin-top:12px;border-top:1px solid var(--line-2);padding-top:4px">
        <button class="settings-row" data-action="open-logout"><div><b>退出登录</b><small>只结束当前会话，本机演示数据全部保留</small></div><span>›</span></button>
        <button class="settings-row" data-action="reset-demo"><div><b>重置演示数据</b><small>清空本机岗位、投递和任务，恢复到初始演示数据</small></div><span>↻</span></button>
      </div>
    </div>
    ${state.account.state === 'pendingDelete' ? `<div class="card roomy" style="margin-top:12px;border-color:#f0d9b8;background:var(--orange-soft)"><div class="between"><div><b style="font-size:12px;color:var(--orange)">账号待删除</b><p class="tiny" style="margin:5px 0 0;color:var(--orange)">删除时间 ${esc(state.account.deleteAt || '')}，期间可撤销。</p></div><button class="btn small secondary" data-action="undo-delete">撤销删除</button></div></div>` : ''}
    <div class="helper-box" style="margin-top:12px"><b>i</b><span>这是可操作 Web 原型：数据保存在本机 localStorage；退出登录只清会话，不删数据；删除账号只演示 7 天冷静期状态。</span></div>
    <p class="small-note" style="text-align:center;margin-top:14px">OfferDesk 用户端 PC 版 · 对齐 PRD v0.3.10 / 接口 v1.9.1 / schema v1.9</p>`);
}

/* ============================================================
   Actions
   ============================================================ */

const SAMPLE_JD = `Java 后端开发工程师
某某科技有限公司 · 杭州 · 20-35K · 14薪

岗位职责
1. 负责核心交易链路的服务设计与开发，保障高并发下的稳定性；
2. 参与订单、库存域的服务拆分与治理。

任职要求
1. 3 年以上 Java 开发经验，熟悉 JVM 内存模型与调优；
2. 熟悉 Spring Boot / MyBatis，有分布式系统开发经验；
3. 熟悉 Kafka，了解消息幂等与顺序性；
4. 有分库分表实践经验者优先；
5. 本科及以上学历。

截止时间：${addDaysISO(14)}`;

function handleClick(event) {
  const target = event.target.closest('[data-action]');
  if (!target) return;
  const action = target.dataset.action;
  const id = target.dataset.id;
  switch (action) {
    case 'navigate':
      navigate(target.dataset.view || 'today', target.dataset.param || null);
      closeDrawer();
      break;
    case 'open-import': openImportModal(); break;
    case 'open-task': openTask(id); break;
    case 'open-app': openAppDrawer(id); break;
    case 'open-compare': navigate('compare', id); closeDrawer(); break;
    case 'set-ledger-filter':
      ledgerFilter = target.dataset.filter || 'ALL';
      ledgerPage = 0;
      renderLedger();
      break;
    case 'ledger-page':
      ledgerPage = Math.max(0, Number(target.dataset.page || 0));
      renderLedgerTable();
      break;
    case 'set-jobs-filter':
      jobsFilter = target.dataset.filter || 'ALL';
      renderJobs();
      break;
    case 'set-range':
      insightsRange = Number(target.dataset.range || 30);
      renderInsights();
      break;
    case 'set-resume-tab':
      resumeTab = target.dataset.tab || 'items';
      renderResume();
      break;
    case 'select-resume-item':
      selectedResumeItemId = id;
      renderResume();
      break;
    case 'new-resume-item': openResumeModal(null); break;
    case 'edit-resume-item': openResumeModal(id); break;
    case 'delete-resume-item': openDeleteResumeModal(id); break;
    case 'save-resume-item': saveResumeItem(); break;
    case 'confirm-delete-resume': confirmDeleteResume(id); break;
    case 'new-version': openVersionModal(); break;
    case 'save-version': saveVersion(); break;
    case 'set-default-version': setDefaultVersion(id); break;
    case 'open-review': openReviewDetail(id); break;
    case 'new-review': openReviewModal(null); break;
    case 'save-review': saveReview(); break;
    case 'review-to-resume': reviewToResume(id); break;
    case 'generate-practice': generatePractice(); break;
    case 'toggle-setting': toggleSetting(target.dataset.key); break;
    case 'export-data': exportData(); break;
    case 'open-delete': openDeleteAccountModal(); break;
    case 'confirm-delete': confirmDeleteAccount(); break;
    case 'undo-delete': undoDeleteAccount(); break;
    case 'open-logout': openLogoutModal(); break;
    case 'confirm-logout': confirmLogout(); break;
    case 'reset-demo': openResetModal(); break;
    case 'confirm-reset': confirmReset(); break;
    case 'login': doLogin(); break;
    case 'focus-search': focusSearch(); break;
    case 'open-apply': openApplyModal(id); break;
    case 'save-apply': saveApply(); break;
    case 'stash-job': stashJob(id); break;
    case 'recalc': recalcJob(id); break;
    case 'open-followup': openFollowupModal(id); break;
    case 'save-followup': saveFollowup(); break;
    case 'app-status': updateStatusFromDrawer(); break;
    case 'app-undo': undoStatus(); break;
    case 'done-app-tasks': doneAppTasks(id); break;
    case 'close-modal': closeModal(); break;
    case 'close-drawer': closeDrawer(); break;
    case 'fill-sample': fillSampleJD(); break;
    case 'parse-jd': parseJD(); break;
    default: break;
  }
}

function handleChange(event) {
  const target = event.target.closest('[data-change]');
  if (!target) return;
  const change = target.dataset.change;
  if (change === 'coverage' || change === 'gate') {
    const job = jobById(target.dataset.job);
    const req = job && (job.requirements || []).find(item => item.id === target.dataset.req);
    if (!job || !req) return;
    if (change === 'coverage') req.coverage = target.value;
    else req.gateState = target.value;
    save();
    renderCompare(job.id);
    showToast('已按新规则重算：' + computeScore(job).score + ' 分');
    return;
  }
  if (change === 'toggle-practice') {
    const item = state.practice.find(practice => practice.id === target.dataset.id);
    if (!item) return;
    item.done = target.checked;
    save();
    renderReview();
    return;
  }
}

function handleInput(event) {
  const target = event.target.closest('[data-search]');
  if (!target) return;
  const scope = target.dataset.search;
  if (scope === 'ledger') {
    ledgerQuery = target.value;
    ledgerPage = 0;
    renderLedgerTable();
  } else if (scope === 'jobs') {
    jobsQuery = target.value;
    renderJobsTable();
  } else if (scope === 'resume') {
    resumeQuery = target.value;
    renderResume();
    const input = $('[data-search="resume"]');
    if (input) {
      input.focus();
      const length = input.value.length;
      input.setSelectionRange(length, length);
    }
  }
}

function openTask(id) {
  const task = state.tasks.find(item => item.id === id);
  if (!task) return;
  if (task.appId) { openAppDrawer(task.appId); return; }
  if (task.jobId) { navigate('compare', task.jobId); return; }
  if (task.title.includes('复盘练习')) { navigate('review'); return; }
  navigate('today');
}

function openAppDrawer(appId) {
  const app = appById(appId);
  if (!app) return;
  const job = jobById(app.jobId);
  if (!job) return;
  drawerAppId = app.id;
  const score = computeScore(job).score;
  const nexts = TRANSITIONS[app.currentStatus] || [];
  const events = (app.events || []).slice().reverse();
  const nextOptions = nexts.map(status => `<option value="${status}">${STATUS_LABEL[status] || status}</option>`).join('');
  openDrawer(`
    <div class="drawer-head">
      <div>
        <div class="crumb">APPLICATION</div>
        <h2>${esc(job.company)} · ${esc(job.title)}</h2>
        <div class="tiny muted" style="margin-top:4px">${esc(job.city)} · ${esc(CHANNEL_LABEL[app.channel] || app.channel)} · ${esc(app.resumeVersion)}</div>
      </div>
      <button class="icon-btn" data-action="close-drawer" aria-label="关闭">✕</button>
    </div>
    <div class="drawer-body">
      <div class="row" style="justify-content:space-between;align-items:flex-start">
        ${statusPill(app.currentStatus, STATUS_CLASS[app.currentStatus])}
        <div class="tiny muted">事件版本 v${app.version}</div>
      </div>
      <div class="kpi-grid" style="grid-template-columns:repeat(3,1fr);margin-top:14px">
        <div class="kpi" style="min-height:82px;padding:12px"><div class="label">匹配分</div><div class="value" style="font-size:28px">${score}</div></div>
        <div class="kpi" style="min-height:82px;padding:12px"><div class="label">投递日期</div><div class="value" style="font-size:20px;font-family:inherit;margin-top:12px">${fmtShort(app.appliedAt)}</div></div>
        <div class="kpi" style="min-height:82px;padding:12px"><div class="label">下一步</div><div class="value" style="font-size:15px;font-family:inherit;margin-top:12px">${esc(nextActionForApp(app))}</div></div>
      </div>
      ${app.note ? `<div class="notice" style="margin-top:12px">${esc(app.note)}</div>` : ''}
      <div class="section-head" style="margin-top:18px"><b>推进状态</b><span>只允许合法流转</span></div>
      ${nexts.length ? `<div class="row" style="align-items:stretch">
        <select class="select" id="next-status" style="flex:1">${nextOptions}</select>
        <button class="btn" data-action="app-status">推进</button>
      </div>` : `<p class="tiny muted">当前为终态，不能继续推进。</p>`}
      <div class="row" style="margin-top:10px">
        <button class="btn secondary small" data-action="app-undo">撤销上一步</button>
        <button class="btn secondary small" data-action="open-followup" data-id="${app.id}">记录跟进</button>
      </div>
      <div class="section-head" style="margin-top:18px"><b>时间线</b><span>只追加，不覆盖</span></div>
      <div>
        ${events.map(event => `<div class="gap-item"><span class="num">${fmtShort(event.at)}</span><div><b>${event.type === 'UNDO' ? '撤销' : (STATUS_LABEL[event.to] || event.type)}${event.type === 'FOLLOW_UP' ? ' · 跟进' : ''}</b><p>${esc(event.note || '')}</p></div></div>`).join('') || '<p class="tiny muted">还没有事件。</p>'}
      </div>
    </div>
    <div class="drawer-foot">
      <button class="btn secondary small" data-action="open-compare" data-id="${job.id}">查看匹配报告</button>
      <button class="btn secondary small" data-action="done-app-tasks" data-id="${app.id}">完成关联任务</button>
      <button class="btn small" data-action="open-followup" data-id="${app.id}">记录一次跟进</button>
    </div>`);
}

function updateStatusFromDrawer() {
  const app = appById(drawerAppId);
  if (!app) return;
  const next = $('#next-status') ? $('#next-status').value : '';
  const allowed = TRANSITIONS[app.currentStatus] || [];
  if (!next || !allowed.includes(next)) {
    showToast('不允许从这个状态直接推进到目标状态');
    return;
  }
  const note = `状态更新为${STATUS_LABEL[next] || next}`;
  app.events.push(EV(next, app.currentStatus, next, todayISO(), note));
  app.currentStatus = next;
  app.version += 1;
  if (['TECH1', 'TECH2', 'HR'].includes(next)) {
    const exists = state.tasks.some(task => task.appId === app.id && !task.done && task.title.includes('面试准备'));
    if (!exists) {
      const job = jobById(app.jobId);
      state.tasks.push({
        id: uid('t'), jobId: app.jobId, appId: app.id, type: 'READY',
        title: `${job ? job.company : '当前岗位'} · 面试准备`,
        detail: '整理项目证据和 3 个反问问题', dueDate: addDaysISO(3), done: false
      });
    }
  }
  if (ENDED_STATUS.has(next)) {
    state.tasks.filter(task => task.appId === app.id && !task.done).forEach(task => { task.done = true; });
  }
  save();
  render();
  openAppDrawer(app.id);
  showToast(`已推进到${STATUS_LABEL[next] || next}，时间线已追加`);
}

function undoStatus() {
  const app = appById(drawerAppId);
  if (!app || !app.events || app.events.length <= 1) {
    showToast('没有可撤销的状态');
    return;
  }
  const last = app.events[app.events.length - 1];
  if (last.type === 'UNDO') {
    showToast('最近一次已经是撤销，不能连续撤销');
    return;
  }
  if (last.type === 'FOLLOW_UP' || !last.from || last.from === last.to) {
    showToast('最近一次不是状态流转，不能撤销状态');
    return;
  }
  const previous = last.from;
  if (!previous) {
    showToast('第一条投递事件不能撤销');
    return;
  }
  app.events.push(EV('UNDO', app.currentStatus, previous, todayISO(), '撤销上一步；原事件保留'));
  app.currentStatus = previous;
  app.version += 1;
  save();
  render();
  openAppDrawer(app.id);
  showToast('已追加撤销事件，历史没有被删除');
}

function doneAppTasks(appId) {
  let count = 0;
  state.tasks.filter(task => task.appId === appId && !task.done).forEach(task => { task.done = true; count += 1; });
  save();
  render();
  if (drawerAppId) openAppDrawer(drawerAppId);
  showToast(count ? `已完成 ${count} 件关联任务` : '没有待完成的关联任务');
}

function openFollowupModal(appId) {
  const app = appById(appId);
  if (!app) return;
  const job = jobById(app.jobId);
  openModal(`
    <div class="modal-head"><div class="between"><div><div class="crumb">FOLLOW UP</div><h2>记录一次跟进</h2></div><button class="icon-btn" data-action="close-modal">✕</button></div></div>
    <div class="modal-body">
      <div class="notice">${esc(job ? `${job.company} · ${job.title}` : '当前岗位')} · ${esc(nextActionForApp(app))}</div>
      <div class="field"><span>建议话术</span><textarea class="textarea" id="follow-message">您好，我是投递 ${esc(job ? job.title : '该岗位')} 的陈同学。想确认一下简历是否已收到、流程大概什么时候推进？如果方便，我可以补充一份相关项目说明。谢谢！</textarea></div>
      <div class="field"><span>跟进结果</span><select class="select" id="follow-result"><option>已回复</option><option>未回复</option><option>已约面</option><option>被拒</option></select></div>
      <div class="field"><span>备注 · 选填</span><textarea class="textarea" id="follow-note" placeholder="HR 说这周会安排笔试……"></textarea></div>
    </div>
    <div class="modal-foot"><button class="btn ghost" data-action="close-modal">取消</button><button class="btn" data-action="save-followup" data-id="${app.id}">保存跟进</button></div>`);
}
function saveFollowup() {
  // 通过最近一次 openFollowupModal 的 id 找回应用
  const id = document.querySelector('[data-action="save-followup"]')?.dataset.id;
  const app = appById(id);
  if (!app) return;
  const result = $('#follow-result') ? $('#follow-result').value : '已跟进';
  const note = $('#follow-note') ? $('#follow-note').value.trim() : '';
  app.events.push(EV('FOLLOW_UP', app.currentStatus, app.currentStatus, todayISO(), `跟进结果：${result}${note ? ' · ' + note : ''}`));
  app.version += 1;
  state.tasks.filter(task => task.appId === app.id && !task.done).forEach(task => { task.done = true; });
  save();
  closeModal();
  render();
  openAppDrawer(app.id);
  showToast('跟进已写入时间线，相关任务已完成');
}

function openApplyModal(jobId) {
  const job = jobById(jobId);
  if (!job) return;
  const existing = appForJob(job.id);
  if (existing) {
    closeModal();
    openAppDrawer(existing.id);
    showToast('这个岗位已经有投递记录');
    return;
  }
  const versions = state.resume.versions || [];
  const current = state.resume.currentVersionId;
  const now = new Date();
  const localTime = `${todayISO()}T${pad(now.getHours())}:${pad(now.getMinutes())}`;
  openModal(`
    <div class="modal-head"><div class="between"><div><div class="crumb">RECORD APPLICATION</div><h2>记录这次投递</h2></div><button class="icon-btn" data-action="close-modal">✕</button></div></div>
    <div class="modal-body">
      <div class="notice">${esc(job.company)} · ${esc(job.title)} · ${esc(job.city)} · 匹配 ${computeScore(job).score}</div>
      <div class="split-2">
        <div class="field"><span>投递时间</span><input class="input" type="datetime-local" id="apply-time" value="${localTime}"></div>
        <div class="field"><span>投递渠道</span><select class="select" id="apply-channel"><option>Boss</option><option>官网</option><option>内推</option><option>其他</option></select></div>
      </div>
      <div class="field"><span>简历版本</span><select class="select" id="apply-resume">${versions.map(version => `<option value="${esc(version.name)}" ${version.id === current ? 'selected' : ''}>${esc(version.name)}${version.id === current ? ' · 当前' : ''}</option>`).join('') || '<option value="未绑定简历">未导入简历 · 仅记录投递</option>'}</select></div>
      <div class="field"><span>备注 · 选填</span><textarea class="textarea" id="apply-note" placeholder="例如：HR 说 3 个工作日内看完简历"></textarea></div>
      <label class="check"><input type="checkbox" id="apply-reminder" checked> 7 天后没有变化，自动生成跟进任务</label>
    </div>
    <div class="modal-foot"><button class="btn ghost" data-action="close-modal">取消</button><button class="btn" data-action="save-apply" data-id="${job.id}">创建投递记录</button></div>`);
}
function saveApply() {
  const jobId = document.querySelector('[data-action="save-apply"]')?.dataset.id;
  const job = jobById(jobId);
  if (!job) return;
  if (appForJob(job.id)) {
    closeModal();
    showToast('这个岗位已经有投递记录');
    return;
  }
  const timeValue = $('#apply-time')?.value || todayISO();
  const appliedAt = timeValue.slice(0, 10);
  const channel = $('#apply-channel')?.value || '其他';
  const resumeVersion = $('#apply-resume')?.value || '未绑定简历';
  const note = $('#apply-note')?.value.trim() || '';
  const reminder = $('#apply-reminder')?.checked;
  const app = {
    id: uid('a'), jobId: job.id, currentStatus: 'APPLIED', version: 1, appliedAt,
    channel, resumeVersion, note,
    events: [EV('APPLIED', null, 'APPLIED', appliedAt, `投递 · ${channel} · ${resumeVersion}`)]
  };
  state.apps.unshift(app);
  job.decision = 'APPLIED';
  if (reminder) {
    state.tasks.unshift({
      id: uid('t'), jobId: job.id, appId: app.id, type: 'READY',
      title: `${job.company} · 跟进进度`, detail: '投递 7 天后若无变化，问一句进度',
      dueDate: addDaysISO(7), done: false
    });
  }
  save();
  closeModal();
  navigate('ledger');
  setTimeout(() => openAppDrawer(app.id), 40);
  showToast('投递记录已创建，时间线已写入');
}

function stashJob(jobId) {
  const job = jobById(jobId);
  if (!job) return;
  job.decision = 'STASHED';
  job.updatedAt = todayISO();
  save();
  navigate('jobs');
  showToast('已暂存，不进入投递漏斗');
}
function recalcJob(jobId) {
  const job = jobById(jobId);
  if (!job) return;
  save();
  renderCompare(job.id);
  showToast('已按当前简历和规则重新计算');
}

function fillSampleJD() {
  const textarea = $('#jd-text');
  if (textarea) textarea.value = SAMPLE_JD;
}
function openImportModal() {
  openModal(`
    <div class="modal-head"><div class="between"><div><div class="crumb">NEW POSTING</div><h2>粘贴一段 JD</h2></div><button class="icon-btn" data-action="close-modal">✕</button></div></div>
    <div class="modal-body">
      <p class="tiny muted" style="margin:0 0 8px">原文会完整保留，解析结果由你逐条确认。P0 只支持粘贴文本。</p>
      <div class="field"><div class="between"><span>职位描述</span><button class="link" data-action="fill-sample">填入示例 JD</button></div><textarea class="textarea" id="jd-text" style="min-height:220px" placeholder="把职位描述完整粘贴进来……"></textarea></div>
      <div id="jd-progress" style="display:none;margin-top:12px">
        <div class="between tiny muted"><span>正在抽取公司、岗位和要求项…</span><span id="jd-percent">0%</span></div>
        <div class="meter" style="margin-top:6px"><i id="jd-bar" style="width:0%"></i></div>
      </div>
      <div class="helper-box" style="margin-top:12px"><b>i</b><span>会解析：公司、岗位、城市、薪资、截止时间和要求项。把握不准的字段会保留低置信度，不会替你编值。</span></div>
    </div>
    <div class="modal-foot"><button class="btn ghost" data-action="close-modal">取消</button><button class="btn" id="parse-jd-btn" data-action="parse-jd">保存并开始解析</button></div>`);
}
function parseJD() {
  const text = $('#jd-text') ? $('#jd-text').value.trim() : '';
  if (text.length < 20) { showToast('JD 太短，请粘贴完整职位描述'); return; }
  const button = $('#parse-jd-btn');
  if (button) button.disabled = true;
  const progress = $('#jd-progress');
  if (progress) progress.style.display = 'block';
  let value = 0;
  if (importTimer) clearInterval(importTimer);
  importTimer = setInterval(() => {
    value = Math.min(100, value + 8);
    const bar = $('#jd-bar');
    const percentEl = $('#jd-percent');
    if (bar) bar.style.width = value + '%';
    if (percentEl) percentEl.textContent = value + '%';
    if (value >= 100) {
      clearInterval(importTimer);
      importTimer = null;
      createJobFromJD(text);
    }
  }, 70);
}
function createJobFromJD(text) {
  const lines = text.split(/\r?\n/).map(line => line.trim()).filter(Boolean);
  const title = lines[0] || '新岗位';
  const second = lines[1] || '';
  const parts = second.split('·').map(part => part.trim()).filter(Boolean);
  const company = parts[0] || (text.match(/([\u4e00-\u9fa5A-Za-z0-9]{2,20})(?:科技|公司|集团|网络|信息)/) || [])[1] || '新公司';
  const cityMatch = text.match(/(北京|上海|杭州|深圳|广州|成都|南京|武汉|西安|苏州)/);
  const city = cityMatch ? cityMatch[1] : '杭州';
  const salaryMatch = text.match(/\d{1,2}-\d{1,2}K[^\s，,·]*/);
  const salary = salaryMatch ? salaryMatch[0] : '薪资待确认';
  const deadlineMatch = text.match(/截止[^0-9]*(\d{4}-\d{2}-\d{2}|\d{2}-\d{2})/);
  const deadline = deadlineMatch ? (deadlineMatch[1].length === 5 ? `${new Date().getFullYear()}-${deadlineMatch[1]}` : deadlineMatch[1]) : addDaysISO(14);
  const duplicate = state.jobs.find(job => job.company === company && job.title === title);
  if (duplicate) {
    closeModal();
    navigate('compare', duplicate.id);
    showToast('检测到相似岗位，已打开原记录');
    return;
  }
  const job = {
    id: uid('j'), company, title, city, salary, deadline,
    source: '粘贴文本', decision: 'UNDECIDED', family: /数据|分析/i.test(title) ? '数据开发' : 'Java 后端',
    updatedAt: todayISO(), note: '从 JD 导入，等待决策',
    requirements: makeReqs({ city, expGate: 'CLOSE', shard: 'MISSING' })
  };
  state.jobs.unshift(job);
  save();
  closeModal();
  navigate('compare', job.id);
  showToast('JD 已保存，匹配报告已生成');
}

function openResumeModal(itemId) {
  const item = itemId ? state.resume.items.find(entry => entry.id === itemId) : null;
  openModal(`
    <div class="modal-head"><div class="between"><div><div class="crumb">RESUME EVIDENCE</div><h2>${item ? '编辑简历条目' : '新建简历条目'}</h2></div><button class="icon-btn" data-action="close-modal">✕</button></div></div>
    <div class="modal-body">
      <input type="hidden" id="resume-id" value="${item ? esc(item.id) : ''}">
      <div class="split-2">
        <div class="field"><span>类别</span><select class="select" id="resume-category">${['项目', '实习', '技能', '复盘'].map(category => `<option ${item && item.category === category ? 'selected' : ''}>${category}</option>`).join('')}</select></div>
        <div class="field"><span>标签 · 逗号分隔</span><input class="input" id="resume-tags" value="${item ? esc((item.tags || []).join('，')) : ''}" placeholder="Kafka，幂等，分库分表"></div>
      </div>
      <div class="field"><span>标题</span><input class="input" id="resume-title" value="${item ? esc(item.title) : ''}" placeholder="例如：订单中心异步化改造"></div>
      <div class="field"><span>证据 · 写成别人可以追问的事实</span><textarea class="textarea" id="resume-evidence" placeholder="做了什么、怎么做的、结果是多少">${item ? esc(item.evidence) : ''}</textarea></div>
    </div>
    <div class="modal-foot"><button class="btn ghost" data-action="close-modal">取消</button><button class="btn" data-action="save-resume-item">保存</button></div>`);
}
function saveResumeItem() {
  const id = $('#resume-id') ? $('#resume-id').value : '';
  const title = $('#resume-title') ? $('#resume-title').value.trim() : '';
  const evidence = $('#resume-evidence') ? $('#resume-evidence').value.trim() : '';
  const category = $('#resume-category') ? $('#resume-category').value : '项目';
  const tags = ($('#resume-tags') ? $('#resume-tags').value : '').split(/[，,]/).map(tag => tag.trim()).filter(Boolean);
  if (!title || !evidence) { showToast('请补全标题和证据'); return; }
  if (id) {
    const item = state.resume.items.find(entry => entry.id === id);
    if (!item) return;
    Object.assign(item, { title, evidence, category, tags });
  } else {
    const item = { id: uid('ri'), title, evidence, category, tags, usedIn: 0 };
    state.resume.items.unshift(item);
    selectedResumeItemId = item.id;
  }
  save();
  closeModal();
  renderResume();
  showToast('简历条目已保存');
}
function openDeleteResumeModal(id) {
  openModal(`
    <div class="modal-head"><div class="between"><div><div class="crumb">DELETE EVIDENCE</div><h2>删除这条证据？</h2></div><button class="icon-btn" data-action="close-modal">✕</button></div></div>
    <div class="modal-body"><p class="tiny muted">删除后不会影响已有报告的历史快照，但后续匹配不再引用这条证据。</p></div>
    <div class="modal-foot"><button class="btn ghost" data-action="close-modal">取消</button><button class="btn danger" data-action="confirm-delete-resume" data-id="${id}">确认删除</button></div>`);
}
function confirmDeleteResume(id) {
  state.resume.items = state.resume.items.filter(item => item.id !== id);
  if (selectedResumeItemId === id) selectedResumeItemId = state.resume.items[0] ? state.resume.items[0].id : null;
  save();
  closeModal();
  renderResume();
  showToast('简历条目已删除');
}
function openVersionModal() {
  openModal(`
    <div class="modal-head"><div class="between"><div><div class="crumb">NEW VERSION</div><h2>新建简历版本</h2></div><button class="icon-btn" data-action="close-modal">✕</button></div></div>
    <div class="modal-body"><div class="field"><span>版本名称</span><input class="input" id="version-name" placeholder="例如：v4 · 数据开发版"></div><p class="tiny muted" style="margin-top:10px">会保存当前 ${state.resume.items.length} 条证据的快照，原版本不会被覆盖。</p></div>
    <div class="modal-foot"><button class="btn ghost" data-action="close-modal">取消</button><button class="btn" data-action="save-version">创建版本</button></div>`);
}
function saveVersion() {
  const name = $('#version-name') ? $('#version-name').value.trim() : '';
  if (!name) { showToast('请填写版本名称'); return; }
  const version = {
    id: uid('v'), name, createdAt: todayISO(), optimizedFor: '通用', isDefault: false,
    itemCount: state.resume.items.length, snapshot: deepCopy(state.resume.items)
  };
  state.resume.versions.push(version);
  save();
  closeModal();
  resumeTab = 'versions';
  renderResume();
  showToast('简历版本已创建');
}
function setDefaultVersion(id) {
  state.resume.versions.forEach(version => { version.isDefault = version.id === id; });
  state.resume.currentVersionId = id;
  save();
  renderResume();
  showToast('默认简历版本已切换');
}

function openReviewModal(reviewId) {
  const review = reviewId ? state.reviews.find(item => item.id === reviewId) : null;
  openModal(`
    <div class="modal-head"><div class="between"><div><div class="crumb">INTERVIEW REVIEW</div><h2>${review ? '编辑复盘' : '录入一次复盘'}</h2></div><button class="icon-btn" data-action="close-modal">✕</button></div></div>
    <div class="modal-body">
      <input type="hidden" id="review-id" value="${review ? esc(review.id) : ''}">
      <div class="split-2">
        <div class="field"><span>公司</span><input class="input" id="review-company" value="${review ? esc((review.companies || [])[0] || '') : ''}" placeholder="例如：美团"></div>
        <div class="field"><span>自评 · 1–5</span><select class="select" id="review-score">${[1, 2, 3, 4, 5].map(score => `<option ${review && review.selfScore === score ? 'selected' : ''}>${score}</option>`).join('')}</select></div>
      </div>
      <div class="field"><span>面试官问的问题</span><input class="input" id="review-question" value="${review ? esc(review.question) : ''}" placeholder="例如：订单表怎么分库分表？"></div>
      <div class="field"><span>这次挂在哪 / 卡在哪</span><textarea class="textarea" id="review-issue" placeholder="例如：分片键和扩容讲不清">${review ? esc(review.issue) : ''}</textarea></div>
      <div class="field"><span>下一次怎么改</span><textarea class="textarea" id="review-action" placeholder="例如：把分片键、扩容过程和监控指标串成 3 句话">${review ? esc(review.action) : ''}</textarea></div>
      <div class="field"><span>状态</span><select class="select" id="review-status">${Object.entries(REVIEW_STATUS).map(([key, label]) => `<option value="${key}" ${review && review.status === key ? 'selected' : ''}>${label}</option>`).join('')}</select></div>
    </div>
    <div class="modal-foot"><button class="btn ghost" data-action="close-modal">取消</button><button class="btn" data-action="save-review">保存复盘</button></div>`);
}
function saveReview() {
  const id = $('#review-id') ? $('#review-id').value : '';
  const company = $('#review-company') ? $('#review-company').value.trim() : '';
  const question = $('#review-question') ? $('#review-question').value.trim() : '';
  const issue = $('#review-issue') ? $('#review-issue').value.trim() : '';
  const action = $('#review-action') ? $('#review-action').value.trim() : '';
  const selfScore = Number($('#review-score') ? $('#review-score').value : 3);
  const status = $('#review-status') ? $('#review-status').value : 'WATCH';
  if (!question || !issue || !action) { showToast('请补全问题、卡点和改进动作'); return; }
  if (id) {
    const review = state.reviews.find(item => item.id === id);
    if (!review) return;
    Object.assign(review, { question, issue, action, selfScore, status, lastSeen: todayISO() });
    if (company) review.companies = [company];
  } else {
    state.reviews.unshift({
      id: uid('rv'), question, companies: company ? [company] : [], selfScore,
      lastSeen: todayISO(), status, issue, action, questionText: question
    });
  }
  save();
  closeModal();
  renderReview();
  showToast('复盘已保存');
}
function openReviewDetail(id) {
  const review = state.reviews.find(item => item.id === id);
  if (!review) return;
  openModal(`
    <div class="modal-head"><div class="between"><div><div class="crumb">QUESTION BANK</div><h2>${esc(review.question)}</h2></div><button class="icon-btn" data-action="close-modal">✕</button></div></div>
    <div class="modal-body">
      <div class="row" style="gap:6px;flex-wrap:wrap"><span class="pill ${REVIEW_CLASS[review.status]}">${REVIEW_STATUS[review.status]}</span><span class="tag">出现 ${(review.companies || []).length} 家</span><span class="tag">自评 ${review.selfScore}/5</span><span class="tag">最近 ${fmtShort(review.lastSeen)}</span></div>
      <div class="divider"></div>
      <div class="tiny muted">挂在哪</div><p class="body" style="margin:5px 0 14px">${esc(review.issue)}</p>
      <div class="tiny muted">下一次怎么改</div><p class="body" style="margin:5px 0 14px">${esc(review.action)}</p>
      <div class="tiny muted">面试官追问</div><p class="body" style="margin:5px 0 0">${esc(review.questionText || '暂未记录')}</p>
    </div>
    <div class="modal-foot"><button class="btn ghost" data-action="close-modal">关闭</button><button class="btn secondary" data-action="new-review">再记一条</button><button class="btn" data-action="review-to-resume" data-id="${review.id}">把改进写进能力库</button></div>`);
}
function reviewToResume(id) {
  const review = state.reviews.find(item => item.id === id);
  if (!review) return;
  state.resume.items.unshift({
    id: uid('ri'), category: '复盘', title: `面试追问 · ${review.question}`,
    evidence: review.action, tags: ['复盘', '面试'], usedIn: 0
  });
  save();
  closeModal();
  navigate('resume');
  showToast('改进已写入能力库');
}
function generatePractice() {
  const undone = state.practice.filter(item => !item.done);
  if (!undone.length) { showToast('准备清单已经全部完成'); return; }
  const exists = state.tasks.some(task => !task.done && task.title === '复盘练习清单');
  if (!exists) {
    state.tasks.unshift({
      id: uid('t'), jobId: null, appId: null, type: 'READY', title: '复盘练习清单',
      detail: `${undone.length} 条待练：${undone.slice(0, 2).map(item => item.text).join('、')}…`,
      dueDate: todayISO(), done: false
    });
  }
  save();
  renderReview();
  showToast(`已生成 ${undone.length} 条练习任务`);
}

function toggleSetting(key) {
  if (!key) return;
  if (key === 'externalParse') {
    state.settings.externalParse = !state.settings.externalParse;
    showToast(state.settings.externalParse ? '已开启外部解析授权' : '已关闭外部解析，仅本机处理');
  } else if (state.settings.reminders[key] != null) {
    state.settings.reminders[key] = !state.settings.reminders[key];
    showToast(state.settings.reminders[key] ? '提醒已开启' : '提醒已关闭，站内任务仍会保留');
  }
  save();
  renderSettings();
}
function exportData() {
  downloadFile('offerdesk-web-data.json', JSON.stringify(state, null, 2), 'application/json');
  showToast('导出文件已生成');
}
function openDeleteAccountModal() {
  openModal(`
    <div class="modal-head"><div class="between"><div><div class="crumb">DELETE ACCOUNT</div><h2>删除账号</h2></div><button class="icon-btn" data-action="close-modal">✕</button></div></div>
    <div class="modal-body">
      <p class="tiny muted">申请后进入 7 天冷静期，期间可以撤销，也可以继续导出。演示版只记录状态，不会真的清理浏览器数据。</p>
      <div class="field"><span>输入“确认注销”继续</span><input class="input" id="confirm-delete-text" placeholder="确认注销"></div>
      <div class="notice" style="margin-top:10px">账号删除与退出登录不同：退出登录只结束会话，数据保留。</div>
    </div>
    <div class="modal-foot"><button class="btn ghost" data-action="close-modal">取消</button><button class="btn danger" data-action="confirm-delete">确认注销</button></div>`);
}
function confirmDeleteAccount() {
  const text = $('#confirm-delete-text') ? $('#confirm-delete-text').value.trim() : '';
  if (text !== '确认注销') { showToast('请输入“确认注销”四个字'); return; }
  state.account.state = 'pendingDelete';
  state.account.deleteAt = addDaysISO(7);
  save();
  closeModal();
  render();
  showToast('账号已进入 7 天冷静期');
}
function undoDeleteAccount() {
  state.account.state = 'active';
  state.account.deleteAt = null;
  save();
  render();
  showToast('已撤销删除，账号恢复正常');
}
function openLogoutModal() {
  openModal(`
    <div class="modal-head"><div class="between"><div><div class="crumb">SIGN OUT</div><h2>退出登录？</h2></div><button class="icon-btn" data-action="close-modal">✕</button></div></div>
    <div class="modal-body"><p class="tiny muted">只会结束当前会话。本机的岗位、投递、任务和能力证据都会保留，下次进入演示还能继续。</p></div>
    <div class="modal-foot"><button class="btn ghost" data-action="close-modal">取消</button><button class="btn" data-action="confirm-logout">确认退出</button></div>`);
}
function confirmLogout() {
  state.loggedIn = false;
  save();
  closeModal();
  closeDrawer();
  renderLogin();
  showToast('已退出登录，本机数据已保留');
}
function openResetModal() {
  openModal(`
    <div class="modal-head"><div class="between"><div><div class="crumb">RESET DEMO</div><h2>重置演示数据？</h2></div><button class="icon-btn" data-action="close-modal">✕</button></div></div>
    <div class="modal-body"><p class="tiny muted">会清空本机保存的岗位、投递、任务和复盘，恢复到初始演示数据。该操作不可撤销。</p></div>
    <div class="modal-foot"><button class="btn ghost" data-action="close-modal">取消</button><button class="btn danger" data-action="confirm-reset">确认重置</button></div>`);
}
function confirmReset() {
  try { localStorage.removeItem(STORE_KEY); } catch (error) {}
  state = seedState();
  state.loggedIn = true;
  save();
  closeModal();
  closeDrawer();
  ledgerFilter = 'ALL';
  ledgerQuery = '';
  ledgerPage = 0;
  jobsFilter = 'ALL';
  jobsQuery = '';
  resumeTab = 'items';
  resumeQuery = '';
  selectedResumeItemId = null;
  navigate('today');
  render();
  showToast('演示数据已重置');
}
function doLogin() {
  state.loggedIn = true;
  save();
  navigate('today');
  render();
  showToast('已进入演示');
}
function focusSearch() {
  const input = $('[data-search]');
  if (input) { input.focus(); return; }
  navigate('jobs');
  setTimeout(() => { const next = $('[data-search="jobs"]'); if (next) next.focus(); }, 40);
}

start();

function start() {
  parseRoute();
  render();
  window.addEventListener('hashchange', () => {
    parseRoute();
    render();
    window.scrollTo({ top: 0, behavior: 'instant' });
  });
  document.addEventListener('click', handleClick);
  document.addEventListener('change', handleChange);
  document.addEventListener('input', handleInput);
  document.addEventListener('keydown', event => {
    if (event.key === 'Escape') { closeModal(); closeDrawer(); }
  });
  $('#drawer-layer').addEventListener('click', event => {
    if (event.target === $('#drawer-layer')) closeDrawer();
  });
  $('#modal-layer').addEventListener('click', event => {
    if (event.target === $('#modal-layer')) closeModal();
  });
}

})();
