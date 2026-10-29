// 登录页资料回显：
// 1. 预览接口返回数据库资料时，弹层直接显示数据库昵称/头像；
// 2. 预览失败时退回本地缓存，避免新手机/旧后端直接显示默认值。
const test = require('node:test')
const assert = require('node:assert/strict')
const automator = require('miniprogram-automator')
const { TOKEN_KEY, WS_ENDPOINT, api, sleep } = require('./helpers')

const PROFILE_KEY = 'offerdesk.lastProfile'
const CACHED_NICKNAME = '缓存昵称'
const DB_NICKNAME = '数据库昵称'

let miniProgram
let page
let previous = {}
let avatarUrl = ''

test.before(async () => {
  miniProgram = await automator.connect({ wsEndpoint: WS_ENDPOINT })
  const me = await api('/me')
  avatarUrl = me.avatar_url || ''
  previous = {
    tokens: await miniProgram.callWxMethod('getStorageSync', TOKEN_KEY),
    profile: await miniProgram.callWxMethod('getStorageSync', PROFILE_KEY),
  }
  await miniProgram.callWxMethod('removeStorageSync', TOKEN_KEY)
  await miniProgram.callWxMethod('setStorageSync', PROFILE_KEY, {
    nickname: CACHED_NICKNAME,
    avatarUrl,
  })
  page = await miniProgram.reLaunch('/pages/login/index')
  await sleep(600)
})

test.after(async () => {
  if (page) {
    try {
      await miniProgram.evaluate(function () {
        const pages = getCurrentPages()
        const current = pages[pages.length - 1]
        if (current && typeof current.closeLoginSheet === 'function') {
          current.closeLoginSheet()
        }
      })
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

async function applyProfile(preview) {
  return miniProgram.evaluate(function (payload) {
    const pages = getCurrentPages()
    const current = pages[pages.length - 1]
    current.applyLoginProfile(payload)
    return current.data
  }, preview)
}

test('预览返回数据库资料时，弹层回显数据库昵称和头像', async () => {
  const data = await applyProfile({
    exists: true,
    nickname: DB_NICKNAME,
    avatar_url: avatarUrl,
  })
  assert.equal(data.profileVisible, true)
  assert.equal(data.nickname, DB_NICKNAME)
  if (avatarUrl) {
    assert.ok(data.avatarPath.endsWith(avatarUrl), `头像没有回显：${data.avatarPath}`)
  } else {
    assert.equal(data.avatarPath, '')
  }
  assert.equal(data.nicknameDirty, false)
  assert.equal(data.avatarDirty, false)
})

test('预览失败时回退到上次本地缓存', async () => {
  const data = await applyProfile(null)
  assert.equal(data.profileVisible, true)
  assert.equal(data.nickname, CACHED_NICKNAME)
  if (avatarUrl) {
    assert.ok(data.avatarPath.endsWith(avatarUrl), `头像没有回显：${data.avatarPath}`)
  }
  assert.equal(data.nicknameDirty, false)
  assert.equal(data.avatarDirty, false)
})
