// 任务中心：已完成任务必须能打开详情，而不是只弹一句「已完成」。
const test = require('node:test')
const assert = require('node:assert/strict')
const {
  close,
  open,
  reLaunch,
  waitForData,
  waitForPage,
} = require('./helpers')

let miniProgram
let page

test.before(async () => {
  miniProgram = await open()
  page = await reLaunch(miniProgram, '/pages/tasks/index')
  await waitForData(page, data => !data.loading, {
    message: '任务中心没有加载完成',
  })
})

test.after(async () => {
  await close(miniProgram)
})

test('已完成任务可以打开只读详情', async (t) => {
  const segments = await page.$$('.segment')
  assert.ok(segments && segments.length >= 2, '找不到任务中心已完成页签')
  await segments[1].tap()
  const done = await waitForData(page, data => data.filter === 'DONE' && !data.loading, {
    message: '已完成任务没有加载完成',
  })

  const cards = await page.$$('.task-card')
  if (!cards || !cards.length) {
    t.skip('当前测试账号没有已完成任务')
    return
  }

  await cards[0].tap()
  const detail = await waitForPage(miniProgram, 'pages/task-detail/index')
  const data = await waitForData(detail, item => item.loading === false && item.readOnly === true, {
    message: '已完成任务没有进入只读详情',
  })

  assert.equal(data.status, 'DONE')
  assert.equal(data.statusText, '已完成')
  assert.ok(data.savedNote !== undefined, '已完成任务没有返回备注')
  assert.ok(data.resultText, '已完成任务没有返回结果文案')
  const completedCard = await detail.$('.completed-card')
  assert.ok(completedCard, '已完成任务详情缺少完成记录卡片')
  assert.equal(await detail.$('.action-bar'), null, '已完成任务不应再显示操作栏')
})
