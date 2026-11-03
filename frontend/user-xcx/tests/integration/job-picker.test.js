// 三级岗位选择器：先大类、再方向，最后才展示具体岗位。
const test = require('node:test')
const assert = require('node:assert/strict')
const { api, close, open, reLaunch, waitForData } = require('./helpers')

let miniProgram
let page

test.before(async () => {
  miniProgram = await open()
  page = await reLaunch(miniProgram, '/pages/job-picker/index')
  await waitForData(page, data => !data.loading && (data.families || []).length > 0, {
    message: '岗位选择器没有加载出职业大类',
  })
})

test.after(async () => {
  await close(miniProgram)
})

test('首屏只展示职业大类，不直接平铺岗位', async () => {
  const data = await page.data()
  assert.equal(data.step, 1)
  assert.ok(data.families.length >= 9, '职业大类没有全部展示')
  assert.equal(data.jobs.length, 0, '未选择方向前不应返回具体岗位')
  assert.ok((await page.$$('.family-card')).length >= 9)
  assert.equal((await page.$$('.picker-job')).length, 0)
})

test('选择大类后进入方向，选择方向后才展示具体岗位', async () => {
  const tech = data => data.familyCode === 'TECH' && data.step === 2
  await (await page.$('.family-card')).tap()
  await waitForData(page, tech, { message: '选择技术研发后没有进入方向步骤' })

  let data = await page.data()
  assert.equal(data.familyCode, 'TECH')
  assert.ok(data.directions.some(item => item.code === 'BACKEND'))
  assert.ok(data.directions.some(item => item.code === 'FRONTEND'))
  assert.equal(data.jobs.length, 0, '方向未选时不应展示岗位')

  const server = await api('/career/job-options?family=TECH&direction=BACKEND')
  const directionIndex = data.directions.findIndex(item => item.code === 'BACKEND')
  const cards = await page.$$('.direction-card')
  await cards[directionIndex].tap()
  await waitForData(page, current => !current.loading && current.directionCode === 'BACKEND'
    && current.step === 3 && current.jobs.length === server.jobs.length
    && current.selectedJob && !current.jobGapLoading, {
    message: '选择后端开发后没有进入岗位步骤',
  })

  data = await page.data()
  assert.equal(data.jobs.length, server.jobs.length)
  assert.equal((await page.$$('.picker-job')).length, 0, '岗位不应再平铺成长列表')
  assert.equal((await page.$$('.job-select-card')).length, 1)
  assert.equal((await page.$$('.job-match-host')).length, 1)
  assert.equal(data.jobLabels.length, server.jobs.length)
  assert.ok(data.jobs.every(job => job.recommendationLabel), '岗位缺少推荐动作标签')
  for (const job of server.jobs) {
    assert.ok(data.jobs.some(item => item.id === job.id), `缺少岗位 ${job.id}`)
  }
})

test('没有岗位的方向显示导入入口', async () => {
  await (await page.$('.crumb')).tap()
  await waitForData(page, data => data.step === 2, { message: '没有回到方向步骤' })
  const data = await page.data()
  const emptyDirection = data.directions.find(item => item.jobCount === 0)
  if (!emptyDirection) {
    return
  }
  const index = data.directions.findIndex(item => item.code === emptyDirection.code)
  const cards = await page.$$('.direction-card')
  await cards[index].tap()
  await waitForData(page, current => !current.loading && current.directionCode === emptyDirection.code
    && current.step === 3, {
    message: '没有进入空方向步骤',
  })
  const current = await page.data()
  assert.equal(current.jobs.length, 0)
  assert.equal((await page.$$('.empty-panel')).length, 1)
})
