/**
 * 按实际小程序逐页截图，产物用于操作手册（替换旧的原型截图）。
 *
 * 前置条件：
 *   1. 微信开发者工具 → 设置 → 安全设置 → 服务端口 已开启；
 *   2. 后端已在 http://127.0.0.1:8080 运行（截图时会登录并拉取真实数据）。
 *
 * 用法：
 *   node capture.js                      # 全量截图
 *   node capture.js --only login,jobs    # 只截指定场景
 *   node capture.js --out <目录>          # 指定输出目录
 *
 * 说明：登录态通过向小程序 Storage 注入本地签发的 access_token 实现，
 * 令牌密钥读取 backend/config/application-local.yml（该文件不入库），
 * 也可以用环境变量 OFFERDESK_JWT_SECRET / OFFERDESK_TOKEN 覆盖。
 */
const fs = require('fs')
const path = require('path')
const crypto = require('crypto')
const automator = require('miniprogram-automator')

const CLI = 'C:\\Program Files (x86)\\Tencent\\微信web开发者工具\\cli.bat'
const PROJECT = path.resolve(__dirname, '../../../frontend/user-xcx')
/** 自动化端口，需与外部启动 CLI 时使用的 --auto-port 一致。 */
const AUTO_PORT = 9420
const DEFAULT_OUT = path.resolve(__dirname, '../../../docs/prototype/png-app')
const API_BASE = 'http://127.0.0.1:8080/api/v1'
const TOKEN_KEY = 'offerdesk.tokens'
const BASE_URL_KEY = 'offerdesk.apiBaseUrl'
/** 截图前的等待时间：等页面数据回来、动画结束。 */
const SETTLE_MS = 1400

function arg(name, fallback) {
  const index = process.argv.indexOf(`--${name}`)
  return index >= 0 && process.argv[index + 1] ? process.argv[index + 1] : fallback
}

const OUT_DIR = arg('out', DEFAULT_OUT)
const ONLY = (arg('only', '') || '').split(',').map(item => item.trim()).filter(Boolean)

/** 从本地配置读取 JWT 密钥；读取失败时要求显式提供环境变量。 */
function jwtSecret() {
  if (process.env.OFFERDESK_JWT_SECRET) return process.env.OFFERDESK_JWT_SECRET
  const local = path.resolve(__dirname, '../../../backend/config/application-local.yml')
  const text = fs.readFileSync(local, 'utf8')
  const match = text.match(/secret:\s*"([^"]+)"/)
  if (!match) throw new Error('未在 application-local.yml 中找到 jwt.secret')
  return match[1]
}

/** 用本地密钥签发一个 2 小时有效的 access_token，等价于正常登录后的令牌。 */
function mintAccessToken(userId) {
  if (process.env.OFFERDESK_TOKEN) return process.env.OFFERDESK_TOKEN
  const b64 = value => Buffer.from(value).toString('base64')
    .replace(/\+/g, '-').replace(/\//g, '_').replace(/=+$/, '')
  const now = Math.floor(Date.now() / 1000)
  const header = b64(JSON.stringify({ alg: 'HS256' }))
  const payload = b64(JSON.stringify({
    sub: String(userId), jti: crypto.randomUUID(), typ: 'access', iat: now, exp: now + 7200,
  }))
  const signature = crypto.createHmac('sha256', jwtSecret())
    .update(`${header}.${payload}`).digest('base64')
    .replace(/\+/g, '-').replace(/\//g, '_').replace(/=+$/, '')
  return `${header}.${payload}.${signature}`
}

const sleep = ms => new Promise(resolve => setTimeout(resolve, ms))

async function shot(miniProgram, name, options = {}) {
  const file = path.join(OUT_DIR, `${name}.png`)
  await sleep(options.wait || SETTLE_MS)
  await miniProgram.screenshot({ path: file })
  const size = fs.statSync(file).size
  console.log(`  ✓ ${name}.png (${Math.round(size / 1024)} KB)`)
}

/** 打开底部弹窗：点元素后用较长等待，确保滑入动画结束。 */
async function tap(page, selector, index = 0) {
  const nodes = await page.$$(selector)
  if (!nodes.length) throw new Error(`选择器未命中：${selector}`)
  await nodes[Math.min(index, nodes.length - 1)].tap()
}

/** 注入/清除登录态与接口地址。 */
async function setSession(miniProgram, { loggedIn, userId }) {
  await miniProgram.callWxMethod('setStorageSync', BASE_URL_KEY, API_BASE)
  if (loggedIn) {
    await miniProgram.callWxMethod('setStorageSync', TOKEN_KEY, {
      accessToken: mintAccessToken(userId),
      refreshToken: 'screenshot-refresh-not-used',
      expiresAt: Date.now() + 7200 * 1000,
    })
  } else {
    await miniProgram.callWxMethod('removeStorageSync', TOKEN_KEY)
  }
}

/** 用真实数据 id 打开详情页，比在列表里点卡片稳定。 */
async function loadContext(token) {
  const get = async path => {
    const res = await fetch(`${API_BASE}${path}`, {
      headers: { Authorization: `Bearer ${token}` },
    })
    if (!res.ok) return null
    const body = await res.json()
    return body.data
  }
  const jobs = await get('/jobs?limit=1')
  const job = jobs && jobs.items && jobs.items[0]
  const applications = await get('/applications?limit=1')
  const application = applications && applications.items && applications.items[0]
  const today = await get('/tasks/today')
  const task = today && ((today.items || [])[0] || (today.overdue || [])[0])
  let reportId = null
  let resumeVersionId = null
  if (job) {
    const reports = await get(`/jobs/${job.id}/reports`)
    const report = reports && (reports.items || [])[0]
    if (report) {
      reportId = report.id
      resumeVersionId = report.resume_version_id
    }
  }
  return {
    jobId: job ? job.id : null,
    jobTitle: job ? job.title : '',
    applicationId: application ? application.id : null,
    taskId: task ? task.id : null,
    reportId,
    resumeVersionId,
  }
}

/** 场景清单：name 为输出文件名，run 负责导航与交互。 */
function scenarios(userId, ctx) {
  return [
    {
      name: 'app-01-login',
      run: async miniProgram => {
        await setSession(miniProgram, { loggedIn: false })
        await miniProgram.reLaunch('/pages/login/index')
      },
    },
    {
      name: 'app-02-login-sheet',
      run: async miniProgram => {
        const page = await miniProgram.currentPage()
        await tap(page, '.login-button')
        await shot(miniProgram, 'app-02-login-sheet', { wait: 900 })
      },
      before: async miniProgram => {
        await setSession(miniProgram, { loggedIn: false })
        await miniProgram.reLaunch('/pages/login/index')
        await sleep(SETTLE_MS)
      },
      skipDefaultShot: true,
    },
    {
      name: 'app-03-today',
      run: async miniProgram => {
        await setSession(miniProgram, { loggedIn: true, userId })
        await miniProgram.reLaunch('/pages/today/index')
      },
    },
    {
      name: 'app-04-jobs-all',
      run: async miniProgram => {
        await miniProgram.reLaunch('/pages/jobs/index')
      },
    },
    {
      name: 'app-05-jobs-stashed',
      run: async miniProgram => {
        await miniProgram.reLaunch('/pages/jobs/index?filter=STASHED')
      },
    },
    {
      name: 'app-06-jobs-import',
      run: async miniProgram => {
        const page = await miniProgram.currentPage()
        // 头部第二个 icon-btn 才是「＋」导入入口（第一个是返回）
        await tap(page, '.icon-btn', 1)
        await shot(miniProgram, 'app-06-jobs-import', { wait: 1000 })
      },
      before: async miniProgram => {
        await miniProgram.reLaunch('/pages/jobs/index')
        await sleep(SETTLE_MS)
      },
      skipDefaultShot: true,
    },
    {
      name: 'app-07-resume',
      run: async miniProgram => {
        await miniProgram.reLaunch('/pages/resume/index')
      },
    },
    {
      name: 'app-08-resume-editor',
      run: async miniProgram => {
        const page = await miniProgram.currentPage()
        // 能力库底部的「＋ 新增一条能力」入口
        await tap(page, '.add-ability')
        await shot(miniProgram, 'app-08-resume-editor', { wait: 1000 })
      },
      before: async miniProgram => {
        await miniProgram.reLaunch('/pages/resume/index')
        await sleep(SETTLE_MS)
      },
      skipDefaultShot: true,
    },
    {
      name: 'app-09-applications',
      run: async miniProgram => {
        await miniProgram.reLaunch('/pages/applications/index')
      },
    },
    {
      name: 'app-10-insights',
      run: async miniProgram => {
        await miniProgram.reLaunch('/pages/insights/index')
      },
    },
    {
      name: 'app-11-tasks',
      run: async miniProgram => {
        await miniProgram.reLaunch('/pages/tasks/index')
      },
    },
    {
      name: 'app-12-me',
      run: async miniProgram => {
        await miniProgram.reLaunch('/pages/me/index')
      },
    },
    {
      name: 'app-13-export',
      run: async miniProgram => {
        await miniProgram.reLaunch('/pages/export/index')
      },
    },
    {
      name: 'app-14-profile',
      run: async miniProgram => {
        await miniProgram.reLaunch('/pages/profile/index')
      },
    },
    // 详情类页面：直接用真实 id 打开，避免在列表里点卡片导致的不稳定
    {
      name: 'app-15-job-detail',
      skipWhen: () => !ctx.jobId,
      run: async miniProgram => {
        await miniProgram.reLaunch(`/pages/job-detail/index?id=${ctx.jobId}`)
      },
    },
    {
      name: 'app-16-report',
      skipWhen: () => !ctx.reportId,
      run: async miniProgram => {
        await miniProgram.reLaunch(`/pages/report/index?id=${ctx.reportId}`)
      },
    },
    {
      name: 'app-17-application-detail',
      skipWhen: () => !ctx.applicationId,
      run: async miniProgram => {
        await miniProgram.reLaunch(`/pages/application-detail/index?id=${ctx.applicationId}`)
      },
    },
    {
      name: 'app-18-task-detail',
      skipWhen: () => !ctx.taskId,
      run: async miniProgram => {
        await miniProgram.reLaunch(`/pages/task-detail/index?id=${ctx.taskId}`)
      },
    },
    {
      name: 'app-19-resume-optimize',
      // 这个页面打开后会同步生成改写建议，需要多等一会儿
      wait: 20000,
      skipWhen: () => !ctx.reportId || !ctx.resumeVersionId,
      run: async miniProgram => {
        await miniProgram.reLaunch(`/pages/resume-optimize/index?report_id=${ctx.reportId}`
          + `&job_id=${ctx.jobId}&source_version_id=${ctx.resumeVersionId}`
          + `&title=${encodeURIComponent(ctx.jobTitle || '')}`)
      },
    },
  ]
}

async function main() {
  const userId = Number(arg('user', '9'))
  const wsEndpoint = arg('ws', `ws://127.0.0.1:${AUTO_PORT}`)
  fs.mkdirSync(OUT_DIR, { recursive: true })
  console.log(`输出目录：${OUT_DIR}`)

  // Windows 上 child_process 不能直接 spawn .bat，因此这里由外部先启动 CLI
  // （cli.bat auto --project <项目> --auto-port 9420），脚本只负责连接。
  const miniProgram = await automator.connect({ wsEndpoint })
  console.log(`开发者工具已连接：${wsEndpoint}`)

  // 先用令牌查一次真实数据，拿到详情页需要的 id
  const ctx = await loadContext(mintAccessToken(userId))
  console.log('数据上下文：', JSON.stringify(ctx))

  const list = scenarios(userId, ctx)
    .filter(item => !ONLY.length || ONLY.includes(item.name))
    .filter(item => {
      if (item.skipWhen && item.skipWhen()) {
        console.log(`  - 跳过 ${item.name}（缺少数据）`)
        return false
      }
      return true
    })
  for (const scenario of list) {
    try {
      if (scenario.before) await scenario.before(miniProgram)
      await scenario.run(miniProgram)
      if (!scenario.skipDefaultShot) {
        await shot(miniProgram, scenario.name, { wait: scenario.wait })
      }
    } catch (error) {
      console.error(`  ✗ ${scenario.name}: ${error.message}`)
    }
  }
  // 注意：不要调用 miniProgram.close()——它会一并结束开发者工具的自动化会话，
  // 想连续跑多个批次时要重新启动 CLI。
  console.log(`完成，共 ${list.length} 个场景`)
}

main().catch(error => {
  console.error('失败：', error.message)
  process.exit(1)
})