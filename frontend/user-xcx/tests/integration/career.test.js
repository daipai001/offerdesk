// 职业方向页：方向结论、大众岗位分、同页具体岗位选择和岗位级缺口。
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
  await waitForData(page, data => !data.loading && !data.jobsLoading
    && data.activeDirection && (data.items || []).length > 0, {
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
  assert.ok(data.familyOptions.length >= 1)
  assert.equal(data.familyPickerLabels.length, data.familyOptions.length)
  assert.equal(data.directionPickerLabels.length,
    data.familyOptions[data.familyPickerIndex].directions.length)
  assert.ok((await page.$$('.broad-picker-group')).length === 1, '没有大众岗位选择框')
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
  const capButtons = await page.$$('.summary-links .inline-action')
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

test('切换方向后大众岗位分和具体岗位选择仍在同一页', async () => {
  page = await reLaunch(miniProgram, '/pages/career/index')
  await waitForData(page, data => !data.loading && !data.jobsLoading
    && data.selectedJob && !data.jobGapLoading, {
    message: '职业方向页没有重新加载完成',
  })
  const before = await page.data()
  const targetIndex = before.featuredItems.findIndex(item =>
    item.directionCode !== before.activeDirectionCode && item.userJobCount > 0)
  if (targetIndex < 0) return
  const target = before.featuredItems[targetIndex]
  const cards = await page.$$('.featured-card')
  await cards[targetIndex].tap()
  const after = await waitForData(page, current =>
    current.activeDirectionCode === target.directionCode
    && !current.jobsLoading
    && current.activeDirection, {
    message: '切换方向后没有更新大众岗位分',
  })
  assert.equal(after.activeDirection.score, target.score)
  const familyIndex = before.familyOptions.findIndex(family => family.code === target.familyCode)
  const family = before.familyOptions[familyIndex]
  const directionIndex = family.directions.findIndex(item => item.directionCode === target.directionCode)
  assert.equal(after.familyPickerIndex, familyIndex)
  assert.equal(after.directionPickerIndex, directionIndex)
  assert.equal(after.directionPickerLabels.length, family.directions.length)
  assert.equal((await page.$$('.direction-summary')).length, 1)
  assert.equal((await page.$$('.job-select-card')).length, after.activeJobs.length ? 1 : 0)
  assert.equal((await miniProgram.currentPage()).path, 'pages/career/index')
})

function sleep(ms) {
  return new Promise(resolve => setTimeout(resolve, ms))
}
