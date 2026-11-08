/**
 * 统一请求封装。
 *
 * 与小程序端 utils/request.js 的约定保持一致：
 *   - 后端响应外层固定是 { code, message, data, request_id }，code === 0 才算成功；
 *   - 认证走 Authorization: Bearer <access_token>，令牌放 localStorage；
 *   - access 过期（401）时先用 refresh 令牌换一次新令牌并重放请求，换不到才退回登录页。
 *
 * 管理端会话：access 2 小时、refresh 30 天且每次刷新轮换；退出登录会吊销服务端会话，
 * 因此本地清令牌之外还要调用 /admin/auth/logout（见 AppLayout）。
 */

/** 后端地址：开发期默认本地 8080，部署时用 VITE_API_BASE_URL 覆盖；生产未配置时走同域相对地址。 */
const BASE_URL = import.meta.env.VITE_API_BASE_URL
  ?? (import.meta.env.DEV ? 'http://127.0.0.1:8080' : '')

const TOKEN_KEY = 'offerdesk.admin.token'
const REFRESH_KEY = 'offerdesk.admin.refresh'

/** 业务错误：带上 HTTP 状态与后端 code，便于页面区分处理。 */
export class ApiError extends Error {
  constructor(message, status, code) {
    super(message)
    this.name = 'ApiError'
    this.status = status
    this.code = code
  }
}

let unauthorizedHandler = null

/** 注册令牌失效回调。 */
export function onUnauthorized(handler) {
  unauthorizedHandler = handler
}

export function getToken() {
  return localStorage.getItem(TOKEN_KEY)
}

export function getRefreshToken() {
  return localStorage.getItem(REFRESH_KEY)
}

/** 登录 / 刷新成功后保存这一对令牌。 */
export function setTokens(accessToken, refreshToken) {
  if (accessToken) {
    localStorage.setItem(TOKEN_KEY, accessToken)
  }
  if (refreshToken) {
    localStorage.setItem(REFRESH_KEY, refreshToken)
  }
}

export function clearToken() {
  localStorage.removeItem(TOKEN_KEY)
  localStorage.removeItem(REFRESH_KEY)
}

/**
 * 用 refresh 令牌换新的 access + 轮换后的 refresh。
 * 并发请求同时 401 时只发一次刷新（single-flight），其余等待同一个 Promise。
 */
let refreshing = null

async function refreshAccessToken() {
  if (refreshing) {
    return refreshing
  }
  refreshing = (async () => {
    const refreshToken = getRefreshToken()
    if (!refreshToken) {
      return null
    }
    try {
      const response = await fetch(`${BASE_URL}/admin/auth/refresh`, {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ refresh_token: refreshToken })
      })
      const payload = await response.json().catch(() => null)
      if (!response.ok || !payload || payload.code !== 0) {
        return null
      }
      setTokens(payload.data.access_token, payload.data.refresh_token)
      return payload.data.access_token
    } catch (error) {
      return null
    }
  })()
  try {
    return await refreshing
  } finally {
    refreshing = null
  }
}

function handleUnauthorized() {
  clearToken()
  if (unauthorizedHandler) {
    unauthorizedHandler()
  }
}

/** 发一次请求，返回原始响应与解析后的外壳；网络错误转成 ApiError。 */
async function send(path, options, token) {
  const headers = {}
  if (token) {
    headers.Authorization = `Bearer ${token}`
  }
  if (options.body !== undefined) {
    headers['Content-Type'] = 'application/json'
  }
  try {
    const response = await fetch(`${BASE_URL}${path}`, {
      method: options.method || 'GET',
      headers,
      body: options.body === undefined ? undefined : JSON.stringify(options.body)
    })
    const payload = await response.json().catch(() => null)
    return { response, payload }
  } catch (error) {
    throw new ApiError('无法连接后端服务，请确认后端已启动', 0, -1)
  }
}

/** 这些入口本身就是凭证交换，401 时不再刷新，避免递归或重复消费票据。 */
const NO_REFRESH_PATHS = new Set([
  '/admin/auth/login',
  '/admin/auth/refresh',
  '/admin/auth/mfa/verify',
  '/admin/auth/captcha'
])

/**
 * 发起一次管理端请求。
 * @param {string} path 形如 /admin/auth/me
 * @param {{ method?: string, body?: object }} options
 */
export async function request(path, options = {}) {
  let { response, payload } = await send(path, options, getToken())
  // 业务接口（包括 /admin/auth/me、mfa 绑定）access 过期时先刷新再重放
  if (response.status === 401 && !NO_REFRESH_PATHS.has(path)) {
    const freshToken = await refreshAccessToken()
    if (freshToken) {
      ;({ response, payload } = await send(path, options, freshToken))
    }
  }

  if (payload === null || typeof payload.code !== 'number') {
    throw new ApiError('服务返回格式异常', response.status, -1)
  }
  if (payload.code !== 0) {
    if (response.status === 401) {
      handleUnauthorized()
    }
    throw new ApiError(payload.message || '请求失败', response.status, payload.code)
  }
  return payload.data
}

async function sendFile(path, token) {
  const headers = {}
  if (token) {
    headers.Authorization = `Bearer ${token}`
  }
  try {
    return await fetch(`${BASE_URL}${path}`, { headers })
  } catch (error) {
    throw new ApiError('无法连接后端服务，请确认后端已启动', 0, -1)
  }
}

/**
 * 下载类接口（CSV 等文件流）：后端成功时返回文件，失败时仍返回 {code,message} 外壳。
 * 这里不解析成功响应体，只解析失败外壳，并把 Content-Disposition 里的文件名带出来。
 */
export async function requestFile(path) {
  let response = await sendFile(path, getToken())
  if (response.status === 401) {
    const freshToken = await refreshAccessToken()
    if (freshToken) {
      response = await sendFile(path, freshToken)
    }
  }

  if (!response.ok) {
    const payload = await response.json().catch(() => null)
    if (response.status === 401) {
      handleUnauthorized()
    }
    throw new ApiError(payload?.message || '下载失败', response.status, payload?.code ?? -1)
  }

  const disposition = response.headers.get('Content-Disposition') || ''
  const matched = disposition.match(/filename="?([^";]+)"?/)
  return {
    blob: await response.blob(),
    fileName: matched ? matched[1] : 'download'
  }
}
