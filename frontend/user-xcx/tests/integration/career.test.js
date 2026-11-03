// 职业方向页：方向结论、常见能力弹层、按方向进入三级岗位选择器。
const test = require('node:test')
const assert = require('node:assert/strict')
const { api, close, open, reLaunch, waitForData } = require('./helpers')

let miniProgram
let page
let recommendation

test.before(async () => {
  recommendation = await api('/career/recommendations')
  miniProgram = await open()
  page = await reLaunch(miniProgram, '/pages/career/index')
  await waitForData(page, data => !data.loading && (data.items || []).length > 0, {
    message: '职业方向页没有加载完成',
  })
})

test.after(async () => {
  await close(miniProgram)
})

test('首屏展示方向结论和前三个方向，不把全部方向铺开', async () => {
  const data = await page.data()
  assert.equal(data.error, '')
  assert.equal(data.items.length, recommendation.items.length)
  assert.equal(data.featuredItems.length, Math.min(3, recommendation.items.length))
  assert.ok(data.headline)
  assert.ok(data.weeklyActions.length > 0, '没有生成本周行动')
  assert.ok((await page.$$('.direction-card')).length >= 1)
})

test('默认方向下有岗位选择框和岗位级缺口卡', async () => {
  const data = await waitForData(page, current => !current.jobsLoading
    && current.activeDirectionCode
    && current.selectedJob
    && !current.jobGapLoading, {
    message: '岗位选择框或缺口卡没有加载完成',
  })
  assert.ok(data.activeJobs.length > 0)
  assert.equal((await page.$$('.job-select-card')).length, 1)
  assert.equal((await page.$$('.job-match-host')).length, 1)
  assert.equal(data.jobLabels.length, data.activeJobs.length)
  assert.ok(data.matchedCaps.length + data.gapCaps.length > 0, '岗位匹配卡没有任何能力项')
})

test('能力修正弹层可以打开并展示可确认/排除的能力', async () => {
  const links = await page.$$('.profile-foot-actions .inline-action')
  assert.ok(links.length >= 2)
  await links[0].tap()
  await waitForData(page, data => data.capabilitySheetVisible, {
    message: '能力修正弹层没有打开',
  })
  const data = await page.data()
  assert.ok(data.capabilityRows.length > 0)
  assert.equal((await page.$$('.cap-manage-row')).length,
    data.capabilityRows.length + data.capabilityExcludedRows.length)
  await (await page.$('.capability-manage-sheet .sheet-close')).tap()
  await waitForData(page, current => !current.capabilitySheetVisible, {
    message: '能力修正弹层没有关闭',
  })
  await sleep(300)
})

test('常见能力弹层只展示标签和基础参考说明', async () => {
  const capButtons = await page.$$('.direction-actions .btn')
  assert.ok(capButtons.length > 0)
  await capButtons[0].tap()
  await waitForData(page, data => data.sheetVisible && !data.sheetLoading, {
    message: '常见能力弹层没有加载完成',
  })
  const data = await page.data()
  const first = recommendation.items[0]
  assert.ok(data.sheetTitle.includes(first.direction_name))
  assert.ok(data.sheetItems.length > 0)
  assert.ok(data.sheetMode)
  // 用户端不展示样本量/精确频率字段
  assert.equal(Object.prototype.hasOwnProperty.call(data.sheetItems[0], 'frequency'), false)
  await (await page.$('.sheet-close')).tap()
  await waitForData(page, current => !current.sheetVisible, { message: '弹层没有关闭' })
  await sleep(500)
})

test('从方向页进入岗位选择器时自动带入大类与方向', async () => {
  page = await reLaunch(miniProgram, '/pages/career/index')
  await waitForData(page, data => !data.loading && (data.items || []).length > 0, {
    message: '职业方向页没有重新加载完成',
  })
  const ctas = await page.$$('.direction-cta')
  assert.ok(ctas.length > 0)
  const target = recommendation.items[0]
  await ctas[0].tap()
  await sleep(1800)
  const picker = await miniProgram.currentPage()
  assert.equal(picker.path, 'pages/job-picker/index')
  const data = await picker.data()
  assert.equal(data.familyCode, target.family_code)
  assert.equal(data.directionCode, target.direction_code)
  assert.equal(data.step, 3)
})

function sleep(ms) {
  return new Promise(resolve => setTimeout(resolve, ms))
}
