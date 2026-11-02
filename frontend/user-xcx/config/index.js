// 接口环境配置。
// 开发环境（微信开发者工具 / 真机联调）默认走开发机后端，同时允许用本地缓存临时覆盖：
//   wx.setStorageSync('offerdesk.apiBaseUrl', 'http://192.168.x.x:8080/api/v1')
// 体验版和正式版必须使用已在小程序后台配置的 HTTPS 合法域名；缓存覆盖只在 develop 生效，
// 避免测试机上的残留地址被带到线上。
const DEV_BASE_URL = 'http://172.16.10.90:8080/api/v1'
const TRIAL_BASE_URL = 'https://trial-api.example.com/api/v1'
const RELEASE_BASE_URL = 'https://api.example.com/api/v1'

function envVersion() {
  try {
    return (wx.getAccountInfoSync().miniProgram.envVersion) || 'develop'
  } catch (e) {
    return 'develop'
  }
}

/**
 * 解析出接口地址与配置错误。
 * 体验版/正式版仍是占位域名时返回 error，由 app.js 启动时弹窗拦截，
 * 而不是让请求悄悄打到 example.com。
 */
function resolveConfig() {
  const version = envVersion()
  if (version === 'develop') {
    const override = wx.getStorageSync('offerdesk.apiBaseUrl')
    return {
      baseUrl: (override || DEV_BASE_URL).replace(/\/+$/, ''),
      error: null,
    }
  }
  const label = version === 'trial' ? '体验版' : '正式版'
  const url = (version === 'trial' ? TRIAL_BASE_URL : RELEASE_BASE_URL).replace(/\/+$/, '')
  if (/example\.com/i.test(url)) {
    return {
      baseUrl: url,
      error: `接口域名未配置：请把 config/index.js 里${label}的地址改成已在小程序后台配置的 HTTPS 合法域名。`,
    }
  }
  return { baseUrl: url, error: null }
}

const resolved = resolveConfig()

module.exports = {
  BASE_URL: resolved.baseUrl,
  CONFIG_ERROR: resolved.error,
  DEV_BASE_URL,
  TRIAL_BASE_URL,
  RELEASE_BASE_URL,
}
