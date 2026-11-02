/**
 * 给本地演示账号补充岗位、匹配报告、投递、面试、任务和导出数据。
 *
 * 默认用户：58；默认接口：http://127.0.0.1:8080/api/v1
 * 可重复执行：已有岗位、报告、投递、面试会跳过，不会重复创建或推进状态。
 *
 * 用法：
 *   node docs/tools/seed-demo-activity.js
 *   node docs/tools/seed-demo-activity.js --user 58
 */
const fs = require('fs')
const path = require('path')
const crypto = require('crypto')

const REPO_ROOT = path.resolve(__dirname, '..', '..')
const API_BASE = (process.env.OFFERDESK_API_BASE_URL || 'http://127.0.0.1:8080/api/v1')
  .replace(/\/+$/, '')
const USER_ID = process.argv.includes('--user')
  ? Number(process.argv[process.argv.indexOf('--user') + 1])
  : 58
const LOCAL_CONFIG = path.join(REPO_ROOT, 'backend/config/application-local.yml')

function mintAccessToken(userId) {
  const text = fs.readFileSync(LOCAL_CONFIG, 'utf8')
  const match = text.match(/^  jwt:\s*\r?\n    secret:\s*["']?([^"'\r\n]+)/m)
  if (!match) throw new Error('application-local.yml 中没有找到 offerdesk.jwt.secret')
  const secret = match[1].trim()
  const b64 = value => Buffer.from(value).toString('base64')
    .replace(/\+/g, '-').replace(/\//g, '_').replace(/=+$/, '')
  const now = Math.floor(Date.now() / 1000)
  const header = b64(JSON.stringify({ alg: 'HS256' }))
  const payload = b64(JSON.stringify({
    sub: String(userId),
    jti: crypto.randomUUID(),
    typ: 'access',
    iat: now,
    exp: now + 7200,
  }))
  const signature = crypto.createHmac('sha256', secret)
    .update(`${header}.${payload}`).digest('base64')
    .replace(/\+/g, '-').replace(/\//g, '_').replace(/=+$/, '')
  return `${header}.${payload}.${signature}`
}

const TOKEN = mintAccessToken(USER_ID)

async function api(method, endpoint, body) {
  const response = await fetch(`${API_BASE}${endpoint}`, {
    method,
    headers: Object.assign(
      { Authorization: `Bearer ${TOKEN}` },
      body === undefined ? {} : { 'Content-Type': 'application/json' },
    ),
    body: body === undefined ? undefined : JSON.stringify(body),
  })
  const payload = await response.json().catch(() => null)
  if (!response.ok || !payload || payload.code !== 0) {
    throw new Error(`${method} ${endpoint} 失败：${payload ? payload.message : response.status}`)
  }
  return payload.data
}

const sleep = ms => new Promise(resolve => setTimeout(resolve, ms))
const isoDaysAgo = days => new Date(Date.now() - days * 86400000).toISOString()
const isoDaysLater = days => new Date(Date.now() + days * 86400000).toISOString()

function jd(company, title, city, salary, duties, requirements) {
  return [
    `公司名称：${company}`,
    `岗位名称：${title}`,
    `工作地点：${city}`,
    `薪资范围：${salary}`,
    '',
    '岗位职责',
    ...duties.map((line, index) => `${index + 1}. ${line}`),
    '',
    '任职要求',
    ...requirements.map((line, index) => `${index + 1}. ${line}`),
  ].join('\n')
}

const NEW_JOBS = [
  {
    company: '广州云启科技有限公司',
    title: '高级前端开发工程师',
    city: '广州',
    salary: '25-40K',
    family: 'TECH',
    channel: 'BOSS',
    status: 'OFFER',
    daysAgo: 28,
    interviews: [
      { round: 'TECH1', daysAgo: 10, completed: true },
      { round: 'TECH2', daysAgo: 7, completed: true },
      { round: 'HR', daysLater: 2, completed: false },
    ],
    jd: jd('广州云启科技有限公司', '高级前端开发工程师', '广州', '25-40K', [
      '负责公司核心 Web 与微信小程序的前端架构、组件库和性能优化。',
      '与产品、设计、后端协作，推动需求从方案到上线的高质量交付。',
    ], [
      '本科及以上学历，3 年以上前端开发经验。',
      '精通 JavaScript、TypeScript、HTML5、CSS3。',
      '熟练使用 Vue3、Vite、Pinia，了解 React。',
      '有小程序、性能优化、工程化与 CI/CD 实践。',
      '具备良好的沟通能力和团队协作精神。',
    ]),
  },
  {
    company: '深圳智联云科技有限公司',
    title: '全栈开发工程师',
    city: '深圳',
    salary: '22-35K',
    family: 'TECH',
    channel: 'REFERRAL',
    status: 'TECH2',
    daysAgo: 24,
    interviews: [
      { round: 'TECH1', daysAgo: 5, completed: true },
      { round: 'TECH2', daysLater: 3, completed: false },
    ],
    jd: jd('深圳智联云科技有限公司', '全栈开发工程师', '深圳', '22-35K', [
      '负责企业协同产品的后端接口、数据模型和前端页面开发。',
      '参与 AI 能力接入、性能优化和线上问题排查。',
    ], [
      '熟悉 Java、Spring Boot、MySQL、Redis。',
      '熟悉 Vue3、TypeScript、HTTP、RESTful API。',
      '了解 Docker、Linux、Git 和 CI/CD。',
      '有 AI 编程工具使用经验，能讲清楚如何提升研发效率。',
      '具备良好的业务理解和团队协作能力。',
    ]),
  },
  {
    company: '广州数澜科技有限公司',
    title: '数据分析师',
    city: '广州',
    salary: '18-28K',
    family: 'DATA',
    channel: 'OFFICIAL',
    status: 'REJECTED',
    daysAgo: 21,
    jd: jd('广州数澜科技有限公司', '数据分析师', '广州', '18-28K', [
      '负责业务指标体系、用户增长分析和经营看板建设。',
      '与产品和运营协作，输出可执行的数据洞察。',
    ], [
      '本科及以上学历，统计学、数学或计算机相关专业。',
      '熟练使用 SQL、Python、Excel 和常见 BI 工具。',
      '有用户增长、留存、转化分析经验。',
      '具备业务理解和沟通表达能力。',
    ]),
  },
  {
    company: '杭州智涌科技有限公司',
    title: 'AI 产品经理',
    city: '杭州',
    salary: '25-40K',
    family: 'PRODUCT',
    channel: 'BOSS',
    status: 'ASSESSMENT',
    daysAgo: 18,
    jd: jd('杭州智涌科技有限公司', 'AI 产品经理', '杭州', '25-40K', [
      '负责 AI 助手产品的需求分析、产品规划和版本迭代。',
      '与算法、研发、设计协作，推动 RAG 和 Agent 能力落地。',
    ], [
      '本科及以上学历，3 年以上产品经理经验。',
      '有 AI、RAG、智能体或大模型产品经验。',
      '熟悉需求分析、原型设计和数据指标。',
      '具备良好的沟通能力和跨团队协作能力。',
    ]),
  },
  {
    company: '上海云杉网络科技有限公司',
    title: 'Java 后端开发工程师',
    city: '上海',
    salary: '20-35K',
    family: 'TECH',
    channel: 'GROUP',
    status: 'VIEWED',
    daysAgo: 15,
    jd: jd('上海云杉网络科技有限公司', 'Java 后端开发工程师', '上海', '20-35K', [
      '负责交易与会员系统的后端服务开发和稳定性建设。',
      '参与高并发、分布式缓存、消息队列和数据库优化。',
    ], [
      '熟悉 Java、Spring Boot、Spring Cloud、MySQL。',
      '熟悉 Redis、消息队列和分布式系统。',
      '熟悉 Linux、Docker、Git 和 CI/CD。',
      '有高并发系统经验者优先。',
      '具备良好的沟通能力和团队协作精神。',
    ]),
  },
  {
    company: '北京星河互娱科技有限公司',
    title: '测试开发工程师',
    city: '北京',
    salary: '18-30K',
    family: 'TECH',
    channel: 'BOSS',
    status: 'HR',
    daysAgo: 12,
    interviews: [
      { round: 'TECH1', daysAgo: 4, completed: true },
      { round: 'TECH2', daysAgo: 2, completed: true },
      { round: 'HR', daysLater: 1, completed: false },
    ],
    jd: jd('北京星河互娱科技有限公司', '测试开发工程师', '北京', '18-30K', [
      '负责服务端和移动端自动化测试、接口测试与质量平台建设。',
      '推动研发流程中的质量门禁和持续集成。',
    ], [
      '熟悉 Python 或 Java，能编写自动化测试脚本。',
      '熟悉接口测试、性能测试和常见测试工具。',
      '了解 Linux、Docker、CI/CD 和 Git。',
      '具备良好的沟通能力和团队协作精神。',
    ]),
  },
  {
    company: '深圳数聚科技有限公司',
    title: '数据开发工程师',
    city: '深圳',
    salary: '20-32K',
    family: 'DATA',
    channel: 'OFFICIAL',
    status: 'NO_RESPONSE',
    daysAgo: 9,
    jd: jd('深圳数聚科技有限公司', '数据开发工程师', '深圳', '20-32K', [
      '负责数据仓库分层、ETL 任务开发和数据质量监控。',
      '支持业务分析、报表和实时数据链路的建设。',
    ], [
      '熟悉 SQL、数据仓库、ETL 和数据建模。',
      '了解 Spark、Flink、Kafka 等大数据组件。',
      '熟悉 Linux、Python 和 Git。',
      '具备业务理解能力和良好的沟通能力。',
    ]),
  },
  {
    company: '广州帆软信息技术有限公司',
    title: 'Web 前端开发工程师',
    city: '广州',
    salary: '16-26K',
    family: 'TECH',
    channel: 'GROUP',
    status: 'WITHDRAWN',
    daysAgo: 6,
    jd: jd('广州帆软信息技术有限公司', 'Web 前端开发工程师', '广州', '16-26K', [
      '负责数据可视化产品的前端页面、组件和交互开发。',
      '参与性能优化、工程化建设和前端规范落地。',
    ], [
      '熟悉 JavaScript、TypeScript、HTML5、CSS3。',
      '熟悉 Vue 或 React，了解 ECharts 等可视化库。',
      '有小程序或数据看板项目经验。',
      '具备良好的沟通能力和团队协作精神。',
    ]),
  },
  {
    company: '广州青芒文化传播有限公司',
    title: '运营助理',
    city: '广州',
    salary: '8-12K',
    family: 'OPERATION',
    channel: 'OTHER',
    status: 'STASHED_NONE',
    daysAgo: 4,
    jd: jd('广州青芒文化传播有限公司', '运营助理', '广州', '8-12K', [
      '协助内容运营、活动执行和用户社群维护。',
      '整理运营数据并输出周报。',
    ], [
      '熟练使用 Excel 和常见办公软件。',
      '有内容运营或社群运营经验。',
      '具备良好的沟通能力和执行力。',
    ]),
  },
  {
    company: '深圳云帆网络科技有限公司',
    title: '产品实习生',
    city: '深圳',
    salary: '150-200元/天',
    family: 'PRODUCT',
    channel: 'OTHER',
    status: 'ABANDONED',
    abandonReason: 'LOCATION',
    daysAgo: 3,
    jd: jd('深圳云帆网络科技有限公司', '产品实习生', '深圳', '150-200元/天', [
      '协助产品经理完成需求分析、竞品调研和原型设计。',
      '跟进需求上线和数据反馈。',
    ], [
      '本科及以上在读，每周至少实习 4 天。',
      '熟悉需求分析、原型工具和基础数据分析。',
      '具备良好的学习能力和沟通能力。',
    ]),
  },
]

const EXISTING_JOBS = [
  {
    title: 'Java 后端开发工程师',
    company: '字节跳动',
    status: 'TECH2',
    channel: 'BOSS',
    daysAgo: 12,
    interviews: [
      { round: 'TECH1', daysAgo: 3, completed: true },
      { round: 'TECH2', daysLater: 1, completed: false },
    ],
  },
  {
    title: '全栈开发工程师',
    company: '汇美时尚集团',
    status: null,
    channel: 'BOSS',
    daysAgo: 8,
    interviews: [
      { round: 'TECH1', daysLater: 2, completed: false },
    ],
  },
]

function statusPath(target) {
  return {
    APPLIED: [],
    VIEWED: ['VIEWED'],
    ASSESSMENT: ['ASSESSMENT'],
    TECH1: ['TECH1'],
    TECH2: ['TECH1', 'TECH2'],
    HR: ['TECH1', 'TECH2', 'HR'],
    OFFER: ['TECH1', 'TECH2', 'HR', 'OFFER'],
    REJECTED: ['REJECTED'],
    NO_RESPONSE: ['NO_RESPONSE'],
    WITHDRAWN: ['WITHDRAWN'],
  }[target] || []
}

async function advanceApplication(application, target) {
  let version = application.version
  let current = application.current_status
  for (const next of statusPath(target)) {
    const result = await api('PATCH', `/applications/${application.id}/status`, {
      to_status: next,
      version,
      note: '演示数据',
    })
    version = result.version
    current = result.current_status
  }
  return { ...application, version, current_status: current }
}

async function ensureInterview(applicationId, interview) {
  const existing = await api('GET', `/applications/${applicationId}/interviews`)
  if ((existing.items || []).some(item => item.round === interview.round)) {
    return
  }
  const scheduledAt = interview.completed
    ? isoDaysAgo(interview.daysAgo || 1)
    : isoDaysLater(interview.daysLater || 1)
  const created = await api('POST', `/applications/${applicationId}/interviews`, {
    round: interview.round,
    scheduled_at: scheduledAt,
    note: `演示${interview.round}面试`,
  })
  if (interview.completed) {
    await api('PATCH', `/interviews/${created.id}`, {
      completed_at: isoDaysAgo(Math.max(0, (interview.daysAgo || 1) - 1)),
      result: 'PASS',
      note: '演示：面试通过',
    })
  }
}

async function findJob(seed) {
  const page = await api('GET', '/jobs?limit=100')
  return (page.items || []).find(item =>
    item.title === seed.title && (item.company || '') === seed.company)
}

async function ensureJob(seed) {
  let existing = await findJob(seed)
  if (!existing) {
    const created = await api('POST', '/jobs', {
      jd_raw: seed.jd,
      channel: seed.channel,
      source_type: 'TEXT',
      title_hint: seed.title,
      decision: seed.status === 'ABANDONED' ? 'ABANDONED' : 'STASHED',
      abandon_reason: seed.abandonReason,
    })
    console.log(`新建岗位 ${created.id} ${seed.company} · ${seed.title}`)
    existing = { id: created.id }
  } else {
    console.log(`复用岗位 ${existing.id} ${seed.company} · ${seed.title}`)
  }

  let detail = await api('GET', `/jobs/${existing.id}`)
  if (detail.parse_status !== 'PARSED' || !detail.requirements || !detail.requirements.length) {
    await api('POST', `/jobs/${detail.id}/parse`, { engine: 'RULE', force: true })
    detail = await api('GET', `/jobs/${detail.id}`)
  }
  if (detail.parse_status !== 'PARSED' || !detail.requirements || !detail.requirements.length) {
    throw new Error(`岗位 ${detail.id} 没有解析出要求项`)
  }

  const updates = {}
  if (detail.company !== seed.company) updates.company = seed.company
  if (detail.title !== seed.title) updates.title = seed.title
  if (detail.city !== seed.city) updates.city = seed.city
  if (detail.salary_range !== seed.salary) updates.salary_range = seed.salary
  if (detail.job_family !== seed.family) updates.job_family = seed.family
  if (Object.keys(updates).length) {
    await api('PATCH', `/jobs/${detail.id}`, Object.assign(updates, { version: detail.version }))
    detail = await api('GET', `/jobs/${detail.id}`)
  }
  return detail
}

async function ensureReport(jobId, resumeVersionId) {
  const reports = await api('GET', `/jobs/${jobId}/reports`)
  if ((reports.items || []).length) {
    return reports.items[0]
  }
  const report = await api('POST', `/jobs/${jobId}/match`, {
    resume_version_id: resumeVersionId,
  })
  console.log(`生成报告 ${report.id} · ${jobId} · ${report.score} 分`)
  return report
}

async function ensureApplication(job, seed, report, resumeVersionId) {
  if (job.application_id) {
    return {
      id: job.application_id,
      current_status: job.application_status,
      version: null,
      existing: true,
    }
  }
  if (seed.status === 'STASHED_NONE' || seed.status === 'ABANDONED') {
    return null
  }
  const application = await api('POST', '/applications', {
    job_id: String(job.id),
    application_channel: seed.channel,
    applied_at: isoDaysAgo(seed.daysAgo || 1),
    report_id: String(report.id),
    resume_version_id: resumeVersionId,
  })
  console.log(`新建投递 ${application.id} · ${job.company} · ${seed.status}`)
  return Object.assign({ existing: false }, application)
}

async function main() {
  const resume = await api('GET', '/resume')
  const resumeVersionId = String(resume.version && resume.version.id
    ? resume.version.id
    : resume.default_version_id)
  if (!resumeVersionId) throw new Error('当前简历没有默认版本，无法生成匹配报告')
  console.log(`用户 ${USER_ID}，当前简历版本 ${resumeVersionId}`)

  for (const seed of EXISTING_JOBS) {
    const job = await findJob(seed)
    if (!job) {
      console.log(`跳过不存在的既有岗位：${seed.company} · ${seed.title}`)
      continue
    }
    const detail = await api('GET', `/jobs/${job.id}`)
    const report = await ensureReport(detail.id, resumeVersionId)
    let application = await ensureApplication(detail, seed, report, resumeVersionId)
    if (!application) continue
    if (!application.existing && seed.status) {
      application = await advanceApplication(application, seed.status)
    }
    for (const interview of seed.interviews || []) {
      await ensureInterview(application.id, interview)
    }
    console.log(`既有岗位 ${detail.id} 投递 ${application.id} 当前状态 ${application.current_status}`)
  }

  for (const seed of NEW_JOBS) {
    const job = await ensureJob(seed)
    if (seed.status === 'STASHED_NONE' || seed.status === 'ABANDONED') {
      console.log(`岗位 ${job.id} 保持 ${seed.status}`)
      continue
    }
    const report = await ensureReport(job.id, resumeVersionId)
    let application = await ensureApplication(job, seed, report, resumeVersionId)
    if (!application) continue
    if (!application.existing && seed.status) {
      application = await advanceApplication(application, seed.status)
    }
    for (const interview of seed.interviews || []) {
      await ensureInterview(application.id, interview)
    }
    console.log(`岗位 ${job.id} 投递 ${application.id} -> ${seed.status}`)
  }

  const doneTasks = await api('GET', '/tasks/done')
  const pending = await api('GET', '/tasks/pending')
  const completable = (doneTasks.items || []).length
    ? []
    : (pending.items || []).filter(item => item.type !== 'DEADLINE').slice(0, 2)
  for (const [index, task] of completable.entries()) {
    await api('PATCH', `/tasks/${task.id}`, {
      action: 'DONE',
      result: index === 0 ? 'REPLIED' : 'UNKNOWN',
      note: '演示：已完成一条任务',
    })
  }
  console.log(`完成任务 ${completable.length} 条`)

  const exports = await api('GET', '/exports')
  if (!(exports.items || []).length) {
    const task = await api('POST', '/exports', { scope: 'ALL', format: 'JSON' })
    for (let i = 0; i < 20; i++) {
      await sleep(500)
      const current = await api('GET', `/exports/${task.export_id}`)
      if (current.status === 'DONE' || current.status === 'FAILED') {
        console.log(`导出任务 ${task.export_id} -> ${current.status}`)
        break
      }
    }
  }

  const stats = await api('GET', '/stats/overview')
  console.log(`完成：岗位 ${stats.counts.jobs}，进行中投递 ${stats.counts.active_applications}，待办 ${stats.counts.pending_tasks}，暂存 ${stats.counts.stashed_jobs}`)
}

main().catch(err => {
  console.error(err)
  process.exit(1)
})

