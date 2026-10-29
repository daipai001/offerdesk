// 接口环境配置。
// 开发环境可以用微信开发者工具/真机联调，同时支持在本地缓存里临时覆盖：
//   wx.setStorageSync('offerdesk.apiBaseUrl', 'http://192.168.x.x:8080/api/v1')
// 体验版和正式版必须替换成已在小程序后台配置的 HTTPS 合法域名。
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

function resolveBaseUrl() {
  // 所有环境都允许本地缓存覆盖，方便真机联调和临时切换环境。
  const override = wx.getStorageSync('offerdesk.apiBaseUrl')
  if (override) return override.replace(/\/+$/, '')
  const version = envVersion()
  if (version === 'develop') {
    return DEV_BASE_URL.replace(/\/+$/, '')
  }
  const url = version === 'trial' ? TRIAL_BASE_URL : RELEASE_BASE_URL
  if (/example\.com/i.test(url)) {
    console.error('OfferDesk: trial/release API domain is still the placeholder, update frontend/user-xcx/config/index.js')
  }
  return url.replace(/\/+$/, '')
}

module.exports = {
  BASE_URL: resolveBaseUrl(),
  DEV_BASE_URL,
  TRIAL_BASE_URL,
  RELEASE_BASE_URL,
}
