/**
 * 批量导入真实 JD，扩充公共岗位能力库。
 *
 * 设计：
 *   1. 用一个专用的「语料导入」账号创建岗位，不污染真实用户；
 *   2. 岗位解析完成后，现有 JobService 会自动写入去标识化公共样本；
 *   3. 公共表不保存 user_id、岗位 id 或原始 JD，脚本只负责投喂真实文本。
 *
 * 用法：
 *   node import-career-corpus.js --file ./jds.jsonl --user-id 59
 *   node import-career-corpus.js --file ./jds.json --user-id 59 --dry-run
 *
 * 输入格式（JSON 数组或 JSONL，每行一个）：
 *   {"title":"Java 后端开发工程师","company":"某公司","city":"上海",
 *    "salary_range":"20-35K","jd_raw":"岗位职责...任职要求..."}
 *
 * 前置：
 *   - 先执行 seed-career-corpus-user.sql 创建专用账号；
 *   - 后端已启动；
 *   - JWT 密钥从 backend/config/application-local.yml 读取，或设置 OFFERDESK_JWT_SECRET。
 */
const fs = require('fs')
const path = require('path')
const crypto = require('crypto')

const REPO_ROOT = path.resolve(__dirname, '../..')
const DEFAULT_API = 'http://127.0.0.1:8080/api/v1'

function arg(name, fallback) {
  const index = process.argv.indexOf(`--${name}`)
  return index >= 0 && process.argv[index + 1] ? process.argv[index + 1] : fallback
}

function flag(name) {
  return process.argv.includes(`--${name}`)
}

function jwtSecret() {
  if (process.env.OFFERDESK_JWT_SECRET) return process.env.OFFERDESK_JWT_SECRET
  const file = path.join(REPO_ROOT, 'backend/config/application-local.yml')
  if (!fs.existsSync(file)) {
    throw new Error('未找到 backend/config/application-local.yml，请设置 OFFERDESK_JWT_SECRET')
  }
  const text = fs.readFileSync(file, 'utf8')
  const match = text.match(/offerdesk:\s*\n\s*jwt:\s*\n\s*secret:\s*["']([^"']+)["']/)
  if (!match) throw new Error('application-local.yml 中没有 offerdesk.jwt.secret')
  return match[1]
}

function base64Url(value) {
  return Buffer.from(value).toString('base64')
    .replace(/\+/g, '-').replace(/\//g, '_').replace(/=+$/, '')
}

function mintToken(userId) {
  const now = Math.floor(Date.now() / 1000)
  const header = base64Url(JSON.stringify({ alg: 'HS256' }))
  const payload = base64Url(JSON.stringify({
    sub: String(userId),
    jti: crypto.randomUUID(),
    typ: 'access',
    iat: now,
    exp: now + 2 * 60 * 60,
  }))
  const data = `${header}.${payload}`
  const signature = crypto.createHmac('sha256', jwtSecret())
    .update(data).digest('base64')
    .replace(/\+/g, '-').replace(/\//g, '_').replace(/=+$/, '')
  return `${data}.${signature}`
}

function readRecords(file) {
  const text = fs.readFileSync(file, 'utf8').replace(/^\uFEFF/, '')
  if (file.toLowerCase().endsWith('.json')) {
    const parsed = JSON.parse(text)
    if (!Array.isArray(parsed)) throw new Error('JSON 文件必须是数组')
    return parsed
  }
  return text.split(/\r?\n/).filter(line => line.trim()).map((line, index) => {
    try {
      return JSON.parse(line)
    } catch (error) {
      throw new Error(`第 ${index + 1} 行不是合法 JSON：${error.message}`)
    }
  })
}

function buildJd(record) {
  const raw = String(record.jd_raw || '').trim()
  if (!raw) throw new Error('缺少 jd_raw')
  const header = [record.title, [record.company, record.city, record.salary_range].filter(Boolean).join(' · ')]
    .filter(Boolean)
    .join('\n')
  return header ? `${header}\n\n${raw}` : raw
}

async function request(api, token, pathname, options = {}) {
  const response = await fetch(`${api}${pathname}`, {
    ...options,
    headers: {
      Authorization: `Bearer ${token}`,
      'Content-Type': 'application/json',
      ...(options.headers || {}),
    },
  })
  const body = await response.json()
  return { status: response.status, body }
}

const sleep = ms => new Promise(resolve => setTimeout(resolve, ms))

async function waitParsed(api, token, jobId, timeoutMs = 60000) {
  const start = Date.now()
  while (Date.now() - start < timeoutMs) {
    const response = await request(api, token, `/jobs/${jobId}/parse`)
    if (response.body.code === 0) {
      const status = response.body.data && response.body.data.parse_status
      if (status === 'PARSED' || status === 'FAILED') return status
    }
    await sleep(1000)
  }
  return 'TIMEOUT'
}

async function main() {
  const file = arg('file')
  const userId = arg('user-id', process.env.OFFERDESK_CORPUS_USER_ID)
  const api = arg('api', process.env.OFFERDESK_API_BASE_URL || DEFAULT_API).replace(/\/+$/, '')
  const dryRun = flag('dry-run')
  if (!file) throw new Error('请用 --file 指定 JD 文件')
  if (!userId) throw new Error('请用 --user-id 指定专用语料账号，或设置 OFFERDESK_CORPUS_USER_ID')

  const records = readRecords(path.resolve(file))
  console.log(`读取 ${records.length} 条 JD，账号 user_id=${userId}，接口 ${api}`)
  if (dryRun) {
    records.forEach((record, index) => {
      console.log(`  ${index + 1}. ${record.title || '(无标题)'} · ${record.city || '城市待补'}`)
    })
    console.log('dry-run：未调用接口')
    return
  }

  const token = mintToken(Number(userId))
  let imported = 0
  let skipped = 0
  let failed = 0

  for (let index = 0; index < records.length; index++) {
    const record = records[index]
    const label = `${index + 1}/${records.length} ${record.title || '(无标题)'}`
    try {
      const jdRaw = buildJd(record)
      const created = await request(api, token, '/jobs', {
        method: 'POST',
        body: JSON.stringify({
          jd_raw: jdRaw,
          channel: 'OTHER',
          source_type: 'TEXT',
          source_url: record.source_url || null,
          title_hint: record.title || null,
        }),
      })
      if (created.body.code !== 0) {
        if (String(created.body.message || '').includes('重复')) {
          skipped++
          console.log(`  - ${label}：已存在，跳过`)
        } else {
          failed++
          console.error(`  ✗ ${label}：${created.body.message || created.status}`)
        }
        continue
      }
      const jobId = created.body.data.id
      const status = await waitParsed(api, token, jobId)
      if (status === 'PARSED') {
        imported++
        console.log(`  ✓ ${label}：job=${jobId}`)
      } else if (status === 'FAILED') {
        failed++
        console.error(`  ✗ ${label}：解析失败，job=${jobId}`)
      } else {
        failed++
        console.error(`  ✗ ${label}：解析超时，job=${jobId}`)
      }
      await sleep(300)
    } catch (error) {
      failed++
      console.error(`  ✗ ${label}：${error.message}`)
    }
  }

  console.log(`\n完成：导入 ${imported}，跳过 ${skipped}，失败 ${failed}`)
  if (failed > 0) process.exitCode = 1
}

main().catch(error => {
  console.error(`失败：${error.message}`)
  process.exit(1)
})
