// 我的能力：版本切换、快捷删除确认。
//
// 只做可逆操作：切换版本后再切回原版本；删除只验证确认弹窗后点取消。
const test = require('node:test')
const assert = require('node:assert/strict')
const {
  api,
  close,
  installModalMock,
  open,
  reLaunch,
  takeModals,
  waitForData,
} = require('./helpers')

let miniProgram
let page
let serverResume

async function openVersionSheet() {
  const entry = await page.$('.version-entry')
  assert.ok(entry, '找不到版本入口 .version-entry')
  await entry.tap()
  return waitForData(page, data => data.versionVisible === true, {
    message: '版本列表没有打开',
  })
}

async function findVersionRow(name) {
  const rows = await page.$$('.version-row')
  assert.ok(rows && rows.length, '版本列表为空')
  for (const row of rows) {
    const text = await row.text()
    if (text.trim().startsWith(name)) return { row, text }
  }
  throw new Error(`版本列表中找不到 ${name}`)
}

async function switchToVersion(name, expectedItems) {
  await openVersionSheet()
  const { row } = await findVersionRow(name)
  const link = await row.$('.link-btn')
  assert.ok(link, `${name} 没有「切换到此版本」入口（可能已经是当前版本）`)
  await link.tap()
  return waitForData(
    page,
    data => data.versionVisible === false &&
      data.defaultVersionName === name &&
      data.rawItems.length === expectedItems,
    { message: `切换到 ${name} 后页面没有加载出 ${expectedItems} 条能力` }
  )
}

test.before(async () => {
  miniProgram = await open()
  page = await reLaunch(miniProgram, '/pages/resume/index')
  serverResume = await api('/resume')
  await waitForData(page, data => !data.loading && data.rawItems.length > 0, {
    message: '我的能力页没有加载出能力条目（请确认后端 8080 可访问、user 9 有简历）',
  })
})

test.after(async () => {
  try {
    // 测试中途失败时也要把当前版本恢复到测试前的状态，避免影响后续手工使用。
    const original = serverResume && serverResume.versions.find(item => item.is_default)
    if (original) {
      const current = await api('/resume')
      const now = current.versions.find(item => item.is_default)
      if (!now || now.id !== original.id) {
        await api(`/resume/versions/${original.id}/switch`, { method: 'POST' })
      }
    }
  } finally {
    await close(miniProgram)
  }
})

test('我的能力页显示当前简历、版本数和能力条目', async () => {
  const data = await page.data()
  assert.equal(data.currentResumeId, String(serverResume.resume.id))
  assert.equal(data.currentResumeName, serverResume.resume.name)
  assert.equal(data.rawItems.length, serverResume.items.length)
  assert.equal(data.versions.length, serverResume.versions.length)
  assert.ok(data.versions.length <= 3, '版本数不应超过 3')

  const stats = await page.$('.ability-stats')
  assert.ok(stats, '找不到能力统计 .ability-stats')
  const statsText = await stats.text()
  assert.match(statsText, new RegExp(`当前能力库 ${serverResume.items.length} 条`))

  const versionCount = await page.$('.version-entry-count')
  assert.ok(versionCount, '找不到版本数 .version-entry-count')
  assert.match(await versionCount.text(), new RegExp(`${serverResume.versions.length} 个`))
})

test('版本列表展示 v1/v2/v3，并能 v1 -> v2 -> v1 切换内容', async () => {
  const v1 = serverResume.versions.find(item => item.name === 'v1')
  const v2 = serverResume.versions.find(item => item.name === 'v2')
  assert.ok(v1, '测试数据缺少 v1')
  assert.ok(v2, '测试数据缺少 v2')
  assert.notEqual(v1.item_count, v2.item_count, 'v1 和 v2 条目数相同，无法验证内容加载')

  const sheet = await openVersionSheet()
  assert.equal(sheet.versions.length, serverResume.versions.length)
  assert.deepEqual(
    sheet.versions.map(item => item.name).sort(),
    serverResume.versions.map(item => item.name).sort()
  )

  const v2Row = await findVersionRow('v2')
  assert.match(v2Row.text, new RegExp(`${v2.item_count} 条能力`))

  const afterSwitch = await switchToVersion('v2', v2.item_count)
  assert.ok(afterSwitch.ability.stats.includes(`当前能力库 ${v2.item_count} 条`),
    `切换后统计栏没有更新：${afterSwitch.ability.stats}`)
  assert.equal(afterSwitch.versions.find(item => item.name === 'v2').isDefault, true)

  const back = await switchToVersion('v1', v1.item_count)
  assert.equal(back.versions.find(item => item.name === 'v1').isDefault, true)
  assert.equal(back.rawItems.length, v1.item_count)
})

test('快捷删除先弹确认框，取消后条目不减少', async () => {
  await installModalMock(miniProgram)
  const before = await page.data()
  const cards = await page.$$('.ability-card')
  assert.ok(cards && cards.length, '能力列表为空，无法测试删除确认')
  const firstCard = cards[0]
  const title = await firstCard.$('.ability-card-title')
  const titleText = title ? (await title.text()).trim() : ''
  const deleteLink = await firstCard.$('.ability-delete-link')
  assert.ok(deleteLink, '能力卡片上没有删除入口 .ability-delete-link')

  await deleteLink.tap()
  await new Promise(resolve => setTimeout(resolve, 500))
  const modals = await takeModals(miniProgram)
  assert.equal(modals.length, 1, '点击删除后没有出现确认弹窗')
  assert.equal(modals[0].title, '删除这条能力？')
  assert.match(modals[0].content, /历史版本快照仍保留/)
  assert.equal(modals[0].confirmText, '删除')
  if (titleText) assert.match(modals[0].content, new RegExp(escapeRegExp(titleText)))

  await new Promise(resolve => setTimeout(resolve, 400))
  const after = await page.data()
  assert.equal(after.rawItems.length, before.rawItems.length, '取消删除后条目数不应变化')

  const serverAfter = await api('/resume')
  assert.equal(serverAfter.items.length, before.rawItems.length, '取消删除后后端条目数不应变化')
})

function escapeRegExp(value) {
  return value.replace(/[.*+?^${}()|[\]\\]/g, '\\$&')
}
