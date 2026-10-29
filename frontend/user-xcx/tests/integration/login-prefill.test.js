// 登录页资料回显：退出后再次打开「确认登录信息」，应带回上次的昵称/头像，
// 而不是每次都从默认「微信用户」开始。
const test = require('node:test')
const assert = require('node:assert/strict')
const automator = require('miniprogram-automator')
const { TOKEN_KEY, WS_ENDPOINT, api, sleep, waitForData } = require('./helpers')

const PROFILE_KEY = 'offerdesk.lastProfile'
const CACHED_NICKNAME = '测试昵称'

let miniProgram
let page
let previous = {}
let cachedAvatar = ''

test.before(async () => {
  miniProgram = await automator.connect({ wsEndpoint: WS_ENDPOINT })
  const me = await api('/me')
  cachedAvatar = me.avatar_url || ''
  previous = {
    tokens: await miniProgram.callWxMethod('getStorageSync', TOKEN_KEY),
    profile: await miniProgram.callWxMethod('getStorageSync', PROFILE_KEY),
  }
  await miniProgram.callWxMethod('removeStorageSync', TOKEN_KEY)
  await miniProgram.callWxMethod('setStorageSync', PROFILE_KEY, {
    nickname: CACHED_NICKNAME,
    // 用当前账号真实存在的头像 URL，避免 <image> 404 触发 onAvatarError 清空路径
    avatarUrl: cachedAvatar,
  })
  page = await miniProgram.reLaunch('/pages/login/index')
  await sleep(600)
})

test.after(async () => {
  if (page) {
    try {
      await page.callMethod('closeLoginSheet')
    } catch (e) {
      // 页面可能已经离开
    }
  }
  if (previous.tokens) {
    await miniProgram.callWxMethod('setStorageSync', TOKEN_KEY, previous.tokens)
  } else {
    await miniProgram.callWxMethod('removeStorageSync', TOKEN_KEY)
  }
  if (previous.profile) {
    await miniProgram.callWxMethod('setStorageSync', PROFILE_KEY, previous.profile)
  } else {
    await miniProgram.callWxMethod('removeStorageSync', PROFILE_KEY)
  }
  await miniProgram.disconnect()
})

test('再次打开登录资料弹层时回显上次的昵称和头像', async () => {
  const button = await page.$('.login-button')
  assert.ok(button, '找不到登录按钮 .login-button')
  await button.tap()

  const data = await waitForData(page, value => value.profileVisible === true, {
    message: '登录资料弹层没有打开',
  })
  assert.equal(data.nickname, CACHED_NICKNAME)
  if (cachedAvatar) {
    assert.ok(data.avatarPath.endsWith(cachedAvatar), `头像没有回显：${data.avatarPath}`)
  } else {
    assert.equal(data.avatarPath, '')
  }
  assert.equal(data.nicknameDirty, false)
  assert.equal(data.avatarDirty, false)
})
