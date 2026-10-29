<script setup>
import { onMounted, reactive, ref } from 'vue'
import { can } from '../stores/auth'
import { getParse, listParses, retryParse, switchToRuleMode } from '../api/parses'

/**
 * 解析任务。
 *
 * 数据来自 analyzer_logs（每次解析尝试一行）：能看到引擎、状态、置信度、耗时、
 * tokens、重试次数与错误类型。详情只展示 ≤120 字的脱敏摘要，不展示 JD 全文。
 * 重试/切规则模式会真实触发一次重新解析（与小程序端同一套逻辑）。
 */
const STATUS_OPTIONS = [
  { value: '', label: '全部状态' },
  { value: 'DONE', label: '已完成' },
  { value: 'FAILED', label: '失败' },
  { value: 'TIMEOUT', label: '超时' },
  { value: 'RUNNING', label: '解析中' }
]
const STATUS_TEXT = { RUNNING: '解析中', DONE: '已完成', FAILED: '失败', TIMEOUT: '超时' }
const ENGINE_OPTIONS = [
  { value: '', label: '全部引擎' },
  { value: 'LLM', label: '大模型' },
  { value: 'RULE', label: '规则' }
]
const ENGINE_TEXT = { LLM: '大模型', RULE: '规则' }
const PAGE_SIZE = 20

const filters = reactive({ q: '', status: '', engine: '' })
const items = ref([])
const total = ref(0)
const nextCursor = ref(null)
const listLoading = ref(false)
const listError = ref('')

const drawerOpen = ref(false)
const detail = ref(null)
const detailLoading = ref(false)
const detailError = ref('')
const actionBusy = ref(false)

function fmt(value) {
  if (!value) return '—'
  const date = new Date(value)
  return Number.isNaN(date.getTime()) ? value : date.toLocaleString('zh-CN', { hour12: false })
}

function confidence(value) {
  if (value === null || value === undefined) return '—'
  return `${(Number(value) * 100).toFixed(0)}%`
}

function pillClass(status) {
  if (status === 'DONE') return 'pill--ok'
  if (status === 'FAILED' || status === 'TIMEOUT') return 'pill--bad'
  return 'pill--wait'
}

async function loadFirstPage() {
  listLoading.value = true
  listError.value = ''
  try {
    const page = await listParses({ ...filters, limit: PAGE_SIZE })
    items.value = page.items || []
    total.value = page.total ?? 0
    nextCursor.value = page.next_cursor || null
  } catch (error) {
    listError.value = error.message
  } finally {
    listLoading.value = false
  }
}

async function loadMore() {
  if (!nextCursor.value || listLoading.value) return
  listLoading.value = true
  try {
    const page = await listParses({ ...filters, cursor: nextCursor.value, limit: PAGE_SIZE })
    items.value = items.value.concat(page.items || [])
    nextCursor.value = page.next_cursor || null
  } catch (error) {
    listError.value = error.message
  } finally {
    listLoading.value = false
  }
}

function resetFilters() {
  filters.q = ''
  filters.status = ''
  filters.engine = ''
  loadFirstPage()
}

async function openDetail(id) {
  drawerOpen.value = true
  detail.value = null
  detailError.value = ''
  detailLoading.value = true
  try {
    detail.value = await getParse(id)
  } catch (error) {
    detailError.value = error.message
  } finally {
    detailLoading.value = false
  }
}

async function runAction(action, tip) {
  actionBusy.value = true
  detailError.value = ''
  try {
    const task = await action()
    detail.value = await getParse(task.id)
    await loadFirstPage()
    if (tip) window.alert(tip)
  } catch (error) {
    detailError.value = error.message
  } finally {
    actionBusy.value = false
  }
}

function doRetry() {
  runAction(() => retryParse(detail.value.id), '已重新解析，结果已刷新。')
}

function doRuleMode() {
  if (!window.confirm('切换到规则模式会用规则引擎重新解析该岗位，并覆盖当前解析结果。确认？')) return
  runAction(() => switchToRuleMode(detail.value.id), '已切换为规则模式并完成解析。')
}

onMounted(loadFirstPage)
</script>

<template>
  <div class="parses">
    <section class="card">
      <form class="filters" @submit.prevent="loadFirstPage">
        <input v-model.trim="filters.q" class="input grow" type="search" placeholder="搜索岗位标题 / 公司 / 用户 / 解析任务 ID" />
        <select v-model="filters.status" class="input">
          <option v-for="option in STATUS_OPTIONS" :key="option.value" :value="option.value">
            {{ option.label }}
          </option>
        </select>
        <select v-model="filters.engine" class="input">
          <option v-for="option in ENGINE_OPTIONS" :key="option.value" :value="option.value">
            {{ option.label }}
          </option>
        </select>
        <button class="btn btn--primary" type="submit" :disabled="listLoading">查询</button>
        <button class="btn" type="button" :disabled="listLoading" @click="resetFilters">重置</button>
        <span class="total">共 {{ total }} 条</span>
      </form>

      <div v-if="listError" class="alert">{{ listError }}</div>

      <table class="grid">
        <thead>
          <tr>
            <th>ID</th>
            <th>用户</th>
            <th>岗位</th>
            <th>引擎</th>
            <th>状态</th>
            <th>置信度</th>
            <th>耗时</th>
            <th>Tokens</th>
            <th>重试</th>
            <th>创建时间</th>
            <th></th>
          </tr>
        </thead>
        <tbody>
          <tr v-for="row in items" :key="row.id">
            <td class="mono">{{ row.id }}</td>
            <td>{{ row.user_name || '—' }}</td>
            <td class="title">{{ row.job_title }}</td>
            <td>{{ ENGINE_TEXT[row.engine] || row.engine }}</td>
            <td><span class="pill" :class="pillClass(row.status)">{{ STATUS_TEXT[row.status] || row.status }}</span></td>
            <td>{{ confidence(row.confidence) }}</td>
            <td>{{ row.latency_ms }} ms</td>
            <td>{{ row.tokens }}</td>
            <td>{{ row.retry_count }}</td>
            <td>{{ fmt(row.created_at) }}</td>
            <td><button class="btn btn--small" type="button" @click="openDetail(row.id)">详情</button></td>
          </tr>
          <tr v-if="!items.length && !listLoading">
            <td class="empty" colspan="11">没有匹配的解析任务（解析在用户端同步执行，这里显示每次尝试的日志）</td>
          </tr>
        </tbody>
      </table>

      <div class="more">
        <button v-if="nextCursor" class="btn" type="button" :disabled="listLoading" @click="loadMore">
          {{ listLoading ? '加载中…' : '加载更多' }}
        </button>
        <span v-else-if="items.length" class="hint">已到末尾</span>
      </div>
    </section>

    <div v-if="drawerOpen" class="drawer-mask" @click.self="drawerOpen = false">
      <aside class="drawer">
        <header class="drawer-head">
          <div>
            <h2>解析任务详情</h2>
            <small v-if="detail" class="mono">#{{ detail.id }} · {{ detail.parse_task_id }}</small>
          </div>
          <button class="btn" type="button" @click="drawerOpen = false">关闭</button>
        </header>

        <p v-if="detailLoading" class="hint">加载中…</p>
        <div v-if="detailError" class="alert">{{ detailError }}</div>

        <template v-if="detail">
          <dl class="facts">
            <div>
              <dt>用户 / 岗位</dt>
              <dd>{{ detail.user_name || '—' }}<br />{{ detail.job_title }}</dd>
            </div>
            <div>
              <dt>引擎 / 状态</dt>
              <dd>{{ ENGINE_TEXT[detail.engine] || detail.engine }} · {{ STATUS_TEXT[detail.status] || detail.status }}</dd>
            </div>
            <div>
              <dt>置信度</dt>
              <dd>{{ confidence(detail.confidence) }}</dd>
            </div>
            <div>
              <dt>耗时 / Tokens</dt>
              <dd>{{ detail.latency_ms }} ms / {{ detail.tokens }}</dd>
            </div>
            <div>
              <dt>重试次数</dt>
              <dd>{{ detail.retry_count }}</dd>
            </div>
            <div>
              <dt>创建时间</dt>
              <dd>{{ fmt(detail.created_at) }}</dd>
            </div>
            <div v-if="detail.cost_cny !== undefined && detail.cost_cny !== null">
              <dt>成本（元）</dt>
              <dd>{{ detail.cost_cny }}</dd>
            </div>
            <div v-if="detail.error_type">
              <dt>错误类型</dt>
              <dd class="mono">{{ detail.error_type }}</dd>
            </div>
            <div>
              <dt>request_id</dt>
              <dd class="mono">{{ detail.request_id || '—' }}</dd>
            </div>
          </dl>

          <section>
            <h3>JD 脱敏摘要</h3>
            <p class="excerpt">{{ detail.redacted_excerpt || '（无原文）' }}</p>
          </section>

          <section class="ops">
            <h3>操作</h3>
            <div class="ops-row">
              <button
                v-if="can('parse.retry')"
                class="btn"
                type="button"
                :disabled="actionBusy || !['FAILED', 'TIMEOUT'].includes(detail.status)"
                @click="doRetry"
              >
                重试解析
              </button>
              <button
                v-if="can('parse.rule')"
                class="btn btn--primary"
                type="button"
                :disabled="actionBusy"
                @click="doRuleMode"
              >
                切换规则模式
              </button>
            </div>
            <p class="hint">
              只有失败或超时的解析可以重试（同引擎）；切换规则模式固定用规则引擎重新解析，不调用外部模型。
            </p>
          </section>
        </template>
      </aside>
    </div>
  </div>
</template>

<style scoped>
.parses {
  display: grid;
  gap: 16px;
}

.filters {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 8px;
  margin-bottom: 16px;
}

.input {
  height: 36px;
  padding: 0 10px;
  border: 1px solid var(--border);
  border-radius: var(--radius);
  background: var(--surface);
  color: var(--text);
}

.input.grow {
  flex: 1;
  min-width: 220px;
}

.input:focus {
  outline: none;
  border-color: var(--brand);
}

.total {
  margin-left: auto;
  color: var(--text-muted);
  font-size: 13px;
}

.grid {
  width: 100%;
  border-collapse: collapse;
}

.grid th,
.grid td {
  padding: 10px 8px;
  border-bottom: 1px solid var(--border);
  text-align: left;
  font-size: 13px;
  white-space: nowrap;
}

.grid th {
  color: var(--text-muted);
  font-weight: 500;
}

.grid .title {
  max-width: 240px;
  overflow: hidden;
  text-overflow: ellipsis;
}

.mono {
  font-family: ui-monospace, "SF Mono", Menlo, Consolas, monospace;
}

.empty {
  color: var(--text-muted);
  text-align: center;
}

.more {
  display: flex;
  justify-content: center;
  margin-top: 16px;
}

.hint {
  color: var(--text-muted);
  font-size: 13px;
  margin: 0;
}

.btn--small {
  height: 28px;
  padding: 0 10px;
  font-size: 13px;
}

.pill {
  display: inline-flex;
  align-items: center;
  height: 22px;
  padding: 0 8px;
  border-radius: 999px;
  background: var(--surface-muted);
  color: var(--text-muted);
  font-size: 12px;
}

.pill--ok {
  background: var(--brand-soft);
  color: var(--brand);
}

.pill--bad {
  background: #fdecea;
  color: var(--danger);
}

.pill--wait {
  background: #fff4e0;
  color: #9a6400;
}

.drawer-mask {
  position: fixed;
  inset: 0;
  display: flex;
  justify-content: flex-end;
  background: rgba(16, 18, 22, 0.35);
  z-index: 20;
}

.drawer {
  width: 560px;
  max-width: 92vw;
  height: 100%;
  padding: 20px;
  background: var(--surface);
  overflow: auto;
  display: grid;
  gap: 16px;
  align-content: start;
}

.drawer-head {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 12px;
}

.drawer-head h2 {
  margin: 0 0 4px;
  font-size: 16px;
}

.drawer-head small {
  color: var(--text-muted);
}

.facts {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 10px;
  margin: 0;
}

.facts div {
  padding: 10px;
  background: var(--surface-muted);
  border-radius: var(--radius);
}

.facts dt {
  color: var(--text-muted);
  font-size: 12px;
  margin-bottom: 4px;
}

.facts dd {
  margin: 0;
  font-size: 13px;
  word-break: break-all;
}

h3 {
  margin: 0 0 8px;
  font-size: 14px;
}

.excerpt {
  margin: 0;
  padding: 12px;
  background: var(--surface-muted);
  border-radius: var(--radius);
  font-size: 13px;
  line-height: 20px;
  white-space: pre-wrap;
  word-break: break-all;
}

.ops {
  border: 1px solid var(--border);
  border-radius: var(--radius-card);
  padding: 14px;
}

.ops-row {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  margin-bottom: 8px;
}
</style>