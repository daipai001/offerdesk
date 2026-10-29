// 「我的」→ AI 使用说明：入口可达，页面把 AI / 规则边界讲清楚。
const test = require('node:test')
const assert = require('node:assert/strict')
const {
  api,
  close,
  open,
  reLaunch,
  waitForData,
  waitForPage,
} = require('./helpers')

let miniProgram
let mePage

test.before(async () => {
  miniProgram = await open()
  mePage = await reLaunch(miniProgram, '/pages/me/index')
  await waitForData(mePage, data => data.loaded === true && data.loading === false, {
    message: '「我的」页面没有加载完成',
  })
})

test.after(async () => {
  await close(miniProgram)
})

test('外部 AI 授权状态与接口一致', async () => {
  const me = await api('/me')
  const data = await mePage.data()
  assert.equal(data.aiConsent, me.ai_consent === true)

  const setting = await mePage.$('#aiSetting')
  assert.ok(setting, '找不到 AI 设置行 #aiSetting')
  const text = await setting.text()
  assert.match(text, /外部 AI 解析/)
  assert.match(text, me.ai_consent ? /已授权/ : /未授权/)
})

test('「哪里用了 AI」打开 AI 使用说明页，并展示 AI / 规则边界', async () => {
  const setting = await mePage.$('#aiSetting')
  assert.ok(setting, '找不到 AI 设置行 #aiSetting')
  const link = await setting.$('.settings-detail')
  assert.ok(link, 'AI 设置行里找不到「哪里用了 AI」入口')
  await link.tap()

  const page = await waitForPage(miniProgram, 'pages/ai-features/index')
  await waitForData(page, data => data !== null, { message: 'AI 使用说明页没有加载' })

  const title = await page.$('.ai-title')
  const names = await page.$$('.ai-name')
  assert.ok(title, '找不到 AI 使用说明页标题')
  assert.match(await title.text(), /AI 负责读懂.*规则负责判断/)
  assert.ok(names && names.length >= 5, 'AI 使用说明页的能力清单太少')

  const text = await page.$('.ai-page')
  const content = await text.text()
  assert.match(content, /会调用外部 AI/)
  assert.match(content, /不会调用 AI/)
  assert.match(content, /JD 解析/)
  assert.match(content, /AUTO/)
  assert.match(content, /匹配分数/)
})
