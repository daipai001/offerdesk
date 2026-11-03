// 岗位详情：字段解析结果、要求项数量、解析来源展示。
const test = require('node:test')
const assert = require('node:assert/strict')
const {
  api,
  close,
  open,
  reLaunch,
  waitForData,
} = require('./helpers')

const JOB_ID = process.env.OFFERDESK_TEST_JOB_ID || '79'
const PARSE_TEXT = { PENDING: '待解析', PARSING: '解析中', PARSED: '已解析', FAILED: '解析失败' }

let miniProgram
let page
let serverJob

test.before(async () => {
  miniProgram = await open()
  serverJob = await api(`/jobs/${JOB_ID}`)
  page = await reLaunch(miniProgram, `/pages/job-detail/index?id=${JOB_ID}`)
  await waitForData(page, data => !data.loading && data.title && data.title !== '待解析岗位', {
    message: `岗位 ${JOB_ID} 详情没有加载完成`,
  })
})

test.after(async () => {
  await close(miniProgram)
})

test('岗位详情展示接口返回的公司、岗位名和解析来源', async () => {
  const data = await page.data()
  assert.equal(data.title, serverJob.title)
  assert.equal(data.company, serverJob.company)
  assert.equal(data.parseStatusText, PARSE_TEXT[serverJob.parse_status] || serverJob.parse_status)

  const expectedSuffix = serverJob.parse_engine === 'AI'
    ? ' · 外部 AI'
    : (serverJob.parse_engine === 'RULE' ? ' · 本地规则' : '')
  assert.equal(data.parseEngineSuffix, expectedSuffix)

  const title = await page.$('.hero-title')
  const company = await page.$('.hero-company')
  const step = await page.$('.hero-step')
  assert.ok(title && company && step, '岗位详情头部元素缺失')
  assert.equal((await title.text()).trim(), serverJob.title)
  assert.equal((await company.text()).trim(), serverJob.company)
  assert.match(await step.text(), new RegExp(PARSE_TEXT[serverJob.parse_status] || serverJob.parse_status))
  if (expectedSuffix) {
    assert.match(await step.text(), new RegExp(expectedSuffix.trim()))
  }
})

test('岗位要求项数量与接口一致，且内容来自解析结果', async () => {
  assert.ok(Array.isArray(serverJob.requirements), '接口没有返回 requirements')
  assert.ok(serverJob.requirements.length > 0, '测试岗位没有要求项')

  const data = await page.data()
  assert.equal(data.requirements.length, serverJob.requirements.length)

  const rows = await page.$$('.req-row')
  assert.equal(rows.length, serverJob.requirements.length, '页面要求项数量与接口不一致')

  const first = serverJob.requirements[0]
  const firstText = await rows[0].text()
  assert.ok(firstText.includes(first.content), `第一条要求没有渲染：${firstText}`)
})

test('岗位能力标签与私人抽取接口一致', async () => {
  assert.ok(Array.isArray(serverJob.capabilities), '接口没有返回 capabilities')
  assert.ok(serverJob.capabilities.length > 0, '测试岗位没有能力抽取结果')

  const data = await page.data()
  assert.equal(data.capabilities.length, serverJob.capabilities.length)
  assert.equal((await page.$$('.cap-tag-row')).length, serverJob.capabilities.length)
  for (const capability of serverJob.capabilities) {
    assert.ok(data.capabilities.some(item => item.code === capability.code),
      `缺少能力 ${capability.code}`)
  }
})
