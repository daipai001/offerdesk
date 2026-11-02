/**
 * 为操作手册截图准备一组演示数据（幂等：重复执行不会造重复记录）。
 *
 * 做三件事：
 *   1. 导入一个「已投岗」岗位（腾讯 · Java 后端开发工程师（支付中台））；
 *   2. 用当前默认简历版本生成一份匹配报告；
 *   3. 记录一条投递（投递时间设为 7 天前，让跟进提醒正好落在今天）。
 *
 * 用法：
 *   node seed-data.js            # 造数据并打印任务中心结果
 *   node seed-data.js --user 58  # 指定用户，默认 58
 */
const fs = require('fs')
const path = require('path')
const crypto = require('crypto')

const API_BASE = 'http://127.0.0.1:8080/api/v1'
const SEED_TITLE_KEYWORD = '小程序开发工程师'
/** 演示岗位的展示字段。 */
const JOB_COMPANY = '美团'
const JOB_TITLE = '小程序开发工程师（到店业务）'
const JOB_CITY = '北京'
const JOB_SALARY = '22-35K'
/** 投递时间往前挪的天数：与默认沉默提醒 7 天对齐，让任务正好今天到期。 */
const APPLIED_DAYS_AGO = 7

/**
 * JD 原文刻意与演示简历（小程序 / Vue3 / ECharts）对齐：
 * 匹配报告能落到真实能力条目上，岗位定制也能产出规则改写建议，截图才有代表性。
 */
const JD_RAW = [
  '岗位职责',
  '1. 负责微信小程序的功能开发与迭代；',
  '2. 负责首屏加载性能优化与分包治理。',
  '',
  '任职要求',
  '1. 本科及以上学历，计算机相关专业，2 年以上 Vue3 或小程序开发经验；',
  '2. 熟悉 ECharts 数据可视化，能独立完成看板开发；',
  '3. 熟悉 Redis 缓存设计，有接口性能优化实践；',
  '4. 有良好的沟通能力与团队协作意识。',
].join('\n')

function arg(name, fallback) {
  const index = process.argv.indexOf(`--${name}`)
  return index >= 0 && process.argv[index + 1] ? process.argv[index + 1] : fallback
}

/** 从本地配置读取 JWT 密钥，签发一个 2 小时有效的 access_token。 */
function mintAccessToken(userId) {
  const local = path.resolve(__dirname, '../../../backend/config/application-local.yml')
  const secret = fs.readFileSync(local, 'utf8').match(/secret:\s*"([^"]+)"/)[1]
  const b64 = value => Buffer.from(value).toString('base64')
    .replace(/\+/g, '-').replace(/\//g, '_').replace(/=+$/, '')
  const now = Math.floor(Date.now() / 1000)
  const header = b64(JSON.stringify({ alg: 'HS256' }))
  const payload = b64(JSON.stringify({
    sub: String(userId), jti: crypto.randomUUID(), typ: 'access', iat: now, exp: now + 7200,
  }))
  const signature = crypto.createHmac('sha256', secret)
    .update(`${header}.${payload}`).digest('base64')
    .replace(/\+/g, '-').replace(/\//g, '_').replace(/=+$/, '')
  return `${header}.${payload}.${signature}`
}

/**
 * 修正岗位的展示字段。
 * 背景：规则解析会用 JD 首行覆盖 title_hint，还会因此把职类判成 DESIGN；
 * 演示数据需要正常标题，所以导入后统一校正一次。
 */
async function correctJobFields(api, job) {
  const detail = await api('GET', `/jobs/${job.id}`)
  if (detail.title === JOB_TITLE && detail.company === JOB_COMPANY) {
    return detail
  }
  await api('PATCH', `/jobs/${job.id}`, {
    company: JOB_COMPANY,
    title: JOB_TITLE,
    city: JOB_CITY,
    salary_range: JOB_SALARY,
    job_family: 'TECH',
    version: detail.version,
  })
  const fixed = await api('GET', `/jobs/${job.id}`)
  console.log(`已修正岗位字段：${fixed.id} ${fixed.title}`)
  return fixed
}

async function main() {
  const userId = Number(arg('user', '58'))
  const token = mintAccessToken(userId)

  const api = async (method, endpoint, body) => {
    const res = await fetch(`${API_BASE}${endpoint}`, {
      method,
      headers: Object.assign(
        { Authorization: `Bearer ${token}` },
        body ? { 'Content-Type': 'application/json' } : {},
      ),
      body: body ? JSON.stringify(body) : undefined,
    })
    const payload = await res.json().catch(() => ({}))
    if (!res.ok || payload.code !== 0) {
      throw new Error(`${method} ${endpoint} 失败：${payload.message || res.status}`)
    }
    return payload.data
  }

  // 1) 岗位：按标题关键字复用，避免重复导入（列表接口不返回 JD 原文）
  const jobs = await api('GET', '/jobs?limit=50')
  let job = (jobs.items || []).find(item => (item.title || '').includes(SEED_TITLE_KEYWORD))
  if (job) {
    console.log(`复用已有岗位：${job.id} ${job.title}`)
  } else {
    const created = await api('POST', '/jobs', {
      jd_raw: JD_RAW,
      channel: 'BOSS',
      title_hint: JOB_TITLE,
      source_type: 'TEXT',
    })
    job = created.job || created
    console.log(`已导入岗位：${job.id}`)
  }

  // 规则解析会用 JD 首行覆盖 title_hint，这里把展示字段修正回来（截图需要正常标题）
  job = await correctJobFields(api, job)

  // 2) 匹配报告：已有就复用，没有就用当前默认简历版本生成
  const reports = await api('GET', `/jobs/${job.id}/reports`)
  let report = (reports.items || [])[0]
  if (report) {
    console.log(`复用已有报告：${report.id}（分数 ${report.score}）`)
  } else {
    const overview = await api('GET', '/resume')
    const versions = overview.versions || []
    const version = versions.find(item => item.isDefault) || versions[0]
    if (!version) throw new Error('当前简历没有可用版本，请先导入一份简历')
    report = await api('POST', `/jobs/${job.id}/match`, { resume_version_id: version.id })
    console.log(`已生成报告：${report.id}（版本 ${version.name}，分数 ${report.score}）`)
  }

  // 3) 投递：同一个岗位只记一条
  const applications = await api('GET', '/applications?limit=50')
  let application = (applications.items || []).find(item => String(item.job_id) === String(job.id))
  if (application) {
    console.log(`复用已有投递：${application.id}`)
  } else {
    const appliedAt = new Date(Date.now() - APPLIED_DAYS_AGO * 24 * 3600 * 1000)
    const offset = -appliedAt.getTimezoneOffset()
    const sign = offset >= 0 ? '+' : '-'
    const pad = value => String(Math.floor(Math.abs(value))).padStart(2, '0')
    const appliedAtText = `${appliedAt.getFullYear()}-${pad(appliedAt.getMonth() + 1)}-${pad(appliedAt.getDate())}`
      + `T10:00:00${sign}${pad(offset / 60)}:${pad(offset % 60)}`
    application = await api('POST', '/applications', {
      job_id: String(job.id),
      report_id: String(report.id),
      resume_version_id: String(report.resume_version_id),
      application_channel: 'BOSS',
      applied_at: appliedAtText,
    })
    console.log(`已记录投递：${application.id}（投递时间 ${appliedAtText}）`)
  }

  // 4) 打印任务中心结果，确认截图时「待处理」有内容
  const today = await api('GET', '/tasks/today')
  const pending = await api('GET', '/tasks/pending')
  console.log('今日任务：', JSON.stringify((today.items || []).map(item => `${item.id}/${item.type}/${item.plan_date}`)))
  console.log('待处理：', JSON.stringify((pending.items || []).map(item => `${item.id}/${item.type}/${item.plan_date}`)))
  console.log('完成。')
}

main().catch(error => {
  console.error('失败：', error.message)
  process.exit(1)
})