// 职业方向三组背景验收：前端、数据、产品。
//
// 前置：
//   1. 后端已启动（默认 http://127.0.0.1:8080）；
//   2. 已执行 docs/tools/seed-career-eval.sql；
//   3. frontend/user-xcx 已安装依赖（复用其 JWT 测试令牌工具）。
//
// 运行：
//   node docs/tools/career-eval-check.js

const path = require('path')
const helper = require(path.join(__dirname,
  '../../frontend/user-xcx/tests/integration/helpers'))

const CASES = [
  { userId: 9101, name: '前端背景', expected: ['FRONTEND', 'FULLSTACK'] },
  { userId: 9102, name: '数据背景', expected: ['DATA_ANALYST', 'DATA_ENGINEER'] },
  { userId: 9103, name: '产品背景', expected: ['PRODUCT'] },
]

async function main() {
  let failed = 0
  for (const item of CASES) {
    const token = helper.createAccessToken(item.userId, 3600)
    const [profile, recommendation] = await Promise.all([
      helper.api('/career/profile', { token }),
      helper.api('/career/recommendations', { token }),
    ])
    const top = (recommendation.items || []).slice(0, 3)
    const topCodes = top.map(entry => entry.direction_code)
    const ok = topCodes.some(code => item.expected.includes(code))
    if (!ok) failed++
    console.log(`${ok ? 'PASS' : 'FAIL'} ${item.name} user=${item.userId}`)
    console.log(`  evidence=${profile.evidence_count} items=${profile.item_count}`)
    console.log(`  top=${top.map(entry =>
      `${entry.direction_code}:${entry.score}:${entry.category}`).join(' | ')}`)
    console.log(`  expected=${item.expected.join(' / ')}`)
  }
  if (failed > 0) {
    console.error(`\n${failed} group(s) failed`)
    process.exitCode = 1
  } else {
    console.log('\nall groups passed')
  }
}

main().catch(error => {
  console.error(error)
  process.exit(1)
})
