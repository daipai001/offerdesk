// 统一请求封装：
// - 自动注入 access_token
// - 401 时用 refresh_token 单飞刷新并重放一次
// - 业务页面只拿 ApiResponse.data，不关心外层 code/message
// 接口地址集中在 config/index.js，按 develop/trial/release 切换。
const { BASE_URL, CONFIG_ERROR } = require('../config/index')
const TOKEN_KEY = 'offerdesk.tokens'

let refreshPromise = null
let authRedirecting = false

/** 接口域名仍是占位时直接拒绝请求，提示由 app.js 启动弹窗负责。 */
function configGuard() {
  if (!CONFIG_ERROR) {
    return null
  }
  return Promise.reject(Object.assign(new Error(CONFIG_ERROR), { code: -2, status: 0 }))
}

function redirectToLogin() {
  if (authRedirecting) return
  authRedirecting = true
  clearTokens()
  wx.reLaunch({
    url: '/pages/login/index',
    complete: () => setTimeout(() => { authRedirecting = false }, 800),
  })
}

function getTokens() {
  return wx.getStorageSync(TOKEN_KEY) || null
}

function saveTokens(tokens) {
  wx.setStorageSync(TOKEN_KEY, tokens)
}

function clearTokens() {
  wx.removeStorageSync(TOKEN_KEY)
}

function buildAuthHeader(header) {
  const finalHeader = Object.assign({}, header)
  const tokens = getTokens()
  if (tokens && tokens.accessToken) {
    finalHeader.Authorization = `Bearer ${tokens.accessToken}`
  }
  return finalHeader
}

function buildHeader(auth, header) {
  const finalHeader = Object.assign({ 'Content-Type': 'application/json' }, header)
  if (auth) {
    const tokens = getTokens()
    if (tokens && tokens.accessToken) {
      finalHeader.Authorization = `Bearer ${tokens.accessToken}`
    }
  }
  return finalHeader
}

function send(path, options) {
  const blocked = configGuard()
  if (blocked) return blocked
  const { method = 'GET', data, auth = true, header = {}, timeout = 60000 } = options
  return new Promise((resolve, reject) => {
    wx.request({
      url: `${BASE_URL}${path}`,
      method,
      data,
      timeout,
      header: buildHeader(auth, header),
      success(res) {
        const body = res.data || {}
        if (res.statusCode >= 200 && res.statusCode < 300 && body.code === 0) {
          resolve(body.data)
          return
        }
        reject(
          Object.assign(new Error(body.message || `HTTP ${res.statusCode}`), {
            code: body.code,
            status: res.statusCode,
            data: body.data,
          })
        )
      },
      fail(err) {
        reject(Object.assign(new Error(err.errMsg || '网络异常'), { code: -1 }))
      },
    })
  })
}

/**
 * 文件上传封装：与 request 一致返回业务 data，并在 401 时刷新令牌后重放一次。
 */
function sendUpload(path, filePath, options = {}) {
  const blocked = configGuard()
  if (blocked) return blocked
  const { name = 'file', formData, header = {} } = options
  return new Promise((resolve, reject) => {
    wx.uploadFile({
      url: `${BASE_URL}${path}`,
      filePath,
      name,
      formData,
      // 不能手动设置 Content-Type，wx.uploadFile 需要自己生成 multipart boundary
      header: buildAuthHeader(header),
      success(res) {
        let body = {}
        try {
          body = JSON.parse(res.data || '{}')
        } catch (e) {
          body = {}
        }
        if (res.statusCode >= 200 && res.statusCode < 300 && body.code === 0) {
          resolve(body.data)
          return
        }
        reject(
          Object.assign(new Error(body.message || `上传失败（HTTP ${res.statusCode}）`), {
            code: body.code,
            status: res.statusCode,
            data: body.data,
          })
        )
      },
      fail(err) {
        reject(Object.assign(new Error(err.errMsg || '上传失败'), { code: -1 }))
      },
    })
  })
}

function upload(path, filePath, options = {}) {
  return sendUpload(path, filePath, options).catch(err => {
    const authFailed = err.status === 401 || err.code === 40101
    if (!authFailed) {
      throw err
    }
    const tokens = getTokens()
    if (!tokens || !tokens.refreshToken) {
      redirectToLogin()
      throw err
    }
    return refreshTokens().then(() => sendUpload(path, filePath, options))
      .catch(refreshErr => {
        if (refreshErr.status === 401 || refreshErr.code === 40101) redirectToLogin()
        throw refreshErr
      })
  })
}

/**
 * refresh_token 只允许单飞：并发的 401 共用同一次刷新，避免轮换后互相失效。
 */
function refreshTokens() {
  if (refreshPromise) {
    return refreshPromise
  }
  const tokens = getTokens()
  if (!tokens || !tokens.refreshToken) {
    return Promise.reject(Object.assign(new Error('登录已失效'), { code: 40101, status: 401 }))
  }

  refreshPromise = send('/auth/refresh', {
    method: 'POST',
    auth: false,
    data: { refresh_token: tokens.refreshToken },
  })
    .then(data => {
      saveTokens({
        accessToken: data.access_token,
        refreshToken: data.refresh_token,
        expiresAt: Date.now() + Number(data.expires_in || 0) * 1000,
      })
      refreshPromise = null
    })
    .catch(err => {
      clearTokens()
      refreshPromise = null
      throw err
    })
  return refreshPromise
}

/**
 * 统一请求封装：业务层只拿 data；401 时自动刷新令牌并重放一次。
 */
function request(path, options = {}) {
  const { auth = true, retry = true } = options
  return send(path, options).catch(err => {
    const authFailed = err.status === 401 || err.code === 40101
    if (!authFailed || !auth || !retry) {
      throw err
    }
    if (!getTokens() || !getTokens().refreshToken) {
      redirectToLogin()
      throw err
    }
    return refreshTokens().then(() => request(path, Object.assign({}, options, { retry: false })))
      .catch(refreshErr => {
        if (refreshErr.status === 401 || refreshErr.code === 40101) redirectToLogin()
        throw refreshErr
      })
  })
}

function assetUrl(path) {
  if (!path) return ''
  if (/^https?:\/\//.test(path)) return path
  return BASE_URL.replace(/\/api\/v1$/, '') + path
}

module.exports = {
  BASE_URL,
  request,
  upload,
  getTokens,
  saveTokens,
  clearTokens,
  refreshTokens,
  assetUrl,
}
