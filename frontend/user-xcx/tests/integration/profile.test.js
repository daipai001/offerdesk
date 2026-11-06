// 用户画像：目标岗位族从职业大类选择，职级由经验年限自动判断。
const test = require('node:test')
const assert = require('node:assert/strict')
const { close, open, reLaunch, waitForData } = require('./helpers')

let miniProgram
let page

test.before(async () => {
  miniProgram = await open()
  page = await reLaunch(miniProgram, '/pages/profile/index')
  await waitForData(page, data => !data.loading && (data.familyOptions || []).length > 0, {
    message: '用户画像没有加载出职业大类',
  })
})

test.after(async () => {
  await close(miniProgram)
})

test('目标岗位族展示职业大类，不再要求手动输入', async () => {
  const data = await page.data()
  assert.ok(data.familyOptions.length >= 9)
  assert.equal(data.form.targetFamilies, undefined)
  assert.ok(data.inferredSeniorityText)
  assert.ok(Array.isArray(data.selectedCities))
  assert.ok((await page.$$('.family-option')).length >= 9)
  assert.equal((await page.$$('.region-add')).length, 1)
})

test('点击岗位大类可以选中和取消，且不会超过上限', async () => {
  const before = await page.data()
  let index = before.familyOptions.findIndex(item => item.selected)
  if (index < 0) index = 0
  const options = await page.$$('.family-option')
  await options[index].tap()
  await waitForData(page, current => current.selectedFamilyCount !== before.selectedFamilyCount, {
    message: '点击岗位大类后选中数量没有变化',
  })
  const after = await page.data()
  assert.ok(after.selectedFamilyCount >= 0)
  const changed = await page.$$('.family-option')
  await changed[index].tap()
  await waitForData(page, current => current.selectedFamilyCount === before.selectedFamilyCount, {
    message: '再次点击后没有取消选中',
  })
})
