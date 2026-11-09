// 小程序自动化集成测试的公共工具。
//
// 前置条件：
//   1. 后端已在 http://127.0.0.1:8080 运行，测试账号默认为 user 58；
//   2. 微信开发者工具已打开本项目，并执行：
//        cli.bat auto --project <repo>/frontend/user-xcx --auto-port 9420 --trust-project
//
// 连接用 automator.connect 而不是 automator.launch：在中文路径 + 中文版开发者工具下
// launch 的 cliPath 解析不可靠，auto + connect 更稳定。
const automator = require('miniprogram-automator')
const crypto = require('crypto')
const fs = require('fs')
const path = require('path')

const REPO_ROOT = path.resolve(__dirname, '../../../..')
const WS_ENDPOINT = process.env.OFFERDESK_AUTOMATION_WS || 'ws://127.0.0.1:9420'
const API_BASE_URL = (process.env.OFFERDESK_API_BASE_URL || 'http://127.0.0.1:8080/api/v1')
  .replace(/\/+$/, '')
const TOKEN_KEY = 'offerdesk.tokens'
const BASE_URL_KEY = 'offerdesk.apiBaseUrl'
const DEFAULT_USER_ID = Number(process.env.OFFERDESK_TEST_USER_ID || 58)

function sleep(ms) {
  return new Promise(resolve => setTimeout(resolve, ms))
}

/** 从本地配置读取用户端 JWT 密钥；测试机没有本地配置时用环境变量兜底。 */
function readJwtSecret() {
  if (process.env.OFFERDESK_TEST_JWT_SECRET) {
    return process.env.OFFERDESK_TEST_JWT_SECRET
  }
  const configFile = path.join(REPO_ROOT, 'backend/config/application-local.yml')
  if (!fs.existsSync(configFile)) {
    throw new Error(
      `找不到 ${configFile}，无法签发测试令牌。` +
      '请复制 backend/config/application-local.example.yml 为 application-local.yml，' +
      '或设置 OFFERDESK_TEST_JWT_SECRET。'
    )
  }
  const text = fs.readFileSync(configFile, 'utf8')
  const match = text.match(/offerdesk:[\s\S]*?\n\s{2}jwt:\s*\n\s{4}secret:\s*["']([^"']+)["']/)
  if (!match) {
    throw new Error('application-local.yml 中没有找到 offerdesk.jwt.secret')
  }
  return match[1]
}

function base64Url(value) {
  return Buffer.from(value)
    .toString('base64')
    .replace(/\+/g, '-')
    .replace(/\//g, '_')
    .replace(/=+$/, '')
}

/** 生成与后端 JwtService 兼容的 access token（仅本地测试使用）。 */
function createAccessToken(userId = DEFAULT_USER_ID, ttlSeconds = 3600) {
  const now = Math.floor(Date.now() / 1000)
  const header = base64Url(JSON.stringify({ alg: 'HS256' }))
  const payload = base64Url(JSON.stringify({
    sub: String(userId),
    jti: crypto.randomUUID(),
    typ: 'access',
    iat: now,
    exp: now + ttlSeconds,
  }))
  const data = `${header}.${payload}`
  const signature = crypto.createHmac('sha256', readJwtSecret())
    .update(data)
    .digest('base64')
    .replace(/\+/g, '-')
    .replace(/\//g, '_')
    .replace(/=+$/, '')
  return `${data}.${signature}`
}

/** 用测试令牌直接调用后端接口，用于校验 UI 背后的数据。 */
async function api(pathname, options = {}) {
  const token = options.token || createAccessToken()
  const response = await fetch(`${API_BASE_URL}${pathname}`, {
    ...options,
    headers: {
      Authorization: `Bearer ${token}`,
      'Content-Type': 'application/json',
      ...(options.headers || {}),
    },
  })
  const body = await response.json()
  if (body.code !== 0) {
    throw new Error(`${pathname} 返回错误：${JSON.stringify(body)}`)
  }
  return body.data
}

async function open() {
  const miniProgram = await automator.connect({ wsEndpoint: WS_ENDPOINT })
  const previousTokens = await miniProgram.callWxMethod('getStorageSync', TOKEN_KEY)
  const previousBaseUrl = await miniProgram.callWxMethod('getStorageSync', BASE_URL_KEY)
  const accessToken = createAccessToken()

  // 开发者工具冷启动时如果缓存里带令牌，登录页可能在页面栈建立前就 switchTab，
  // 留下一个空白页（pageStack 为空、currentPage 取不到元数据）。
  // 这时先清令牌并强制 reLaunch 登录页，把运行时页面栈重新建起来。
  let stack = []
  try {
    stack = await miniProgram.pageStack()
  } catch (e) {
    stack = []
  }
  if (!stack || stack.length === 0) {
    await miniProgram.callWxMethod('removeStorageSync', TOKEN_KEY)
    await miniProgram.callWxMethod('reLaunch', { url: '/pages/login/index' })
    await sleep(800)
  }

  await miniProgram.callWxMethod('setStorageSync', TOKEN_KEY, {
    accessToken,
    refreshToken: '',
    expiresAt: Date.now() + 3600 * 1000,
  })
  await miniProgram.callWxMethod('setStorageSync', BASE_URL_KEY, API_BASE_URL)

  miniProgram.__integrationPreviousStorage = { previousTokens, previousBaseUrl }
  miniProgram.__integrationAccessToken = accessToken
  return miniProgram
}

async function close(miniProgram) {
  if (!miniProgram) return
  if (miniProgram.__integrationModalMocked) {
    try {
      await miniProgram.restoreWxMethod('showModal')
    } catch (e) {
      // 开发者工具会话已经断开时忽略
    }
    miniProgram.__integrationModalMocked = false
  }
  try {
    const saved = miniProgram.__integrationPreviousStorage || {}
    if (saved.previousTokens) {
      await miniProgram.callWxMethod('setStorageSync', TOKEN_KEY, saved.previousTokens)
    } else {
      await miniProgram.callWxMethod('removeStorageSync', TOKEN_KEY)
    }
    if (saved.previousBaseUrl) {
      await miniProgram.callWxMethod('setStorageSync', BASE_URL_KEY, saved.previousBaseUrl)
    } else {
      await miniProgram.callWxMethod('removeStorageSync', BASE_URL_KEY)
    }
  } finally {
    await miniProgram.disconnect()
  }
}

async function reLaunch(miniProgram, url) {
  const page = await miniProgram.reLaunch(url)
  if (!page) {
    throw new Error(`reLaunch ${url} 失败：没有返回页面`)
  }
  return page
}

/** 等待当前页面切换到指定 path（navigateTo/switchTab 是异步的）。 */
async function waitForPage(miniProgram, expectedPath, options = {}) {
  const { timeout = 10000, interval = 200 } = options
  const start = Date.now()
  let currentPath = ''
  while (Date.now() - start < timeout) {
    const page = await miniProgram.currentPage()
    currentPath = page ? page.path : ''
    if (currentPath === expectedPath) return page
    await sleep(interval)
  }
  throw new Error(`等待页面 ${expectedPath} 超时，当前页面是 ${currentPath || '未知'}`)
}

/** 轮询页面 data，直到条件成立或超时。 */
async function waitForData(page, predicate, options = {}) {
  const {
    timeout = 15000,
    interval = 200,
    message = '',
  } = options
  const start = Date.now()
  let last
  while (Date.now() - start < timeout) {
    last = await page.data()
    if (predicate(last)) return last
    await sleep(interval)
  }
  const preview = JSON.stringify(last)
  throw new Error(
    `${message || '等待页面数据超时'}（${page.path}，${timeout}ms）\n最近一次数据：` +
    (preview.length > 800 ? `${preview.slice(0, 800)}…` : preview)
  )
}

/**
 * 把 wx.showModal 替换成可观测、可控制结果的实现。
 * 默认走「取消」，避免测试误删数据；需要确认时改 __integrationModalDecision。
 */
async function installModalMock(miniProgram) {
  await miniProgram.evaluate(function () {
    wx.__integrationModals = []
    wx.__integrationModalDecision = { confirm: false }
  })
  await miniProgram.mockWxMethod('showModal', function (options) {
    const store = wx.__integrationModals || (wx.__integrationModals = [])
    store.push({
      title: options.title || '',
      content: options.content || '',
      confirmText: options.confirmText || '',
      cancelText: options.cancelText || '',
      showCancel: options.showCancel !== false,
    })
    const decision = wx.__integrationModalDecision || {}
    const result = { confirm: !!decision.confirm, cancel: !decision.confirm }
    if (typeof options.success === 'function') options.success(result)
    if (typeof options.complete === 'function') options.complete(result)
  })
  miniProgram.__integrationModalMocked = true
}

async function takeModals(miniProgram) {
  return miniProgram.evaluate(function () {
    const list = wx.__integrationModals || []
    wx.__integrationModals = []
    return list
  })
}

async function setModalDecision(miniProgram, confirm) {
  await miniProgram.evaluate(function (value) {
    wx.__integrationModalDecision = { confirm: !!value }
  }, confirm)
}

module.exports = {
  API_BASE_URL,
  DEFAULT_USER_ID,
  REPO_ROOT,
  TOKEN_KEY,
  WS_ENDPOINT,
  api,
  close,
  createAccessToken,
  installModalMock,
  open,
  reLaunch,
  setModalDecision,
  sleep,
  takeModals,
  waitForData,
  waitForPage,
}
