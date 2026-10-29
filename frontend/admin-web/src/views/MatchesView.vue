<script setup>
import { onMounted, reactive, ref } from 'vue'
import { can } from '../stores/auth'
import { getMatch, listMatches, reviewMatch } from '../api/matches'

/**
 * 匹配质量。
 *
 * 只展示分数、覆盖、门槛、证据条数与复核元数据；不展示匹配细节 items/gaps。
 * 复核写最终状态（待复核/已复核/已标记异常）并落审计，复核历史从审计还原。
 */
const STATUS_OPTIONS = [
  { value: '', label: '全部状态' },
  { value: 'PENDING', label: '待复核' },
  { value: 'REVIEWED', label: '已复核' },
  { value: 'FLAGGED', label: '已标记异常' }
]
const STATUS_TEXT = { PENDING: '待复核', REVIEWED: '已复核', FLAGGED: '已标记异常' }
const PAGE_SIZE = 20

const filters = reactive({ q: '', reviewStatus: '', minScore: '' })
const items = ref([])
const total = ref(0)
const nextCursor = ref(null)
const listLoading = ref(false)
const listError = ref('')

const drawerOpen = ref(false)
const detail = ref(null)
const detailLoading = ref(false)
const detailError = ref('')
const noteInput = ref('')
const actionBusy = ref(false)

function fmt(value) {
  if (!value) return '—'
  const date = new Date(value)
  return Number.isNaN(date.getTime()) ? value : date.toLocaleString('zh-CN', { hour12: false })
}

function percent(value) {
  if (value === null || value === undefined) return '—'
  return `${(Number(value) * 100).toFixed(0)}%`
}

function pillClass(status) {
  if (status === 'REVIEWED') return 'pill--ok'
  if (status === 'FLAGGED') return 'pill--bad'
  return 'pill--wait'
}

async function loadFirstPage() {
  listLoading.value = true
  listError.value = ''
  try {
    const page = await listMatches({ ...filters, limit: PAGE_SIZE })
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
    const page = await listMatches({ ...filters, cursor: nextCursor.value, limit: PAGE_SIZE })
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
  filters.reviewStatus = ''
  filters.minScore = ''
  loadFirstPage()
}

async function openDetail(id) {
  drawerOpen.value = true
  detail.value = null
  detailError.value = ''
  noteInput.value = ''
  detailLoading.value = true
  try {
    detail.value = await getMatch(id)
  } catch (error) {
    detailError.value = error.message
  } finally {
    detailLoading.value = false
  }
}

async function review(target) {
  actionBusy.value = true
  detailError.value = ''
  try {
    await reviewMatch(detail.value.id, target, noteInput.value.trim() || undefined)
    detail.value = await getMatch(detail.value.id)
    await loadFirstPage()
  } catch (error) {
    detailError.value = error.message
  } finally {
    actionBusy.value = false
  }
}

onMounted(loadFirstPage)
</script>

<template>
  <div class="matches">
    <section class="card">
      <form class="filters" @submit.prevent="loadFirstPage">
        <input v-model.trim="filters.q" class="input grow" type="search" placeholder="搜索岗位标题 / 公司 / 用户" />
        <select v-model="filters.reviewStatus" class="input">
          <option v-for="option in STATUS_OPTIONS" :key="option.value" :value="option.value">
            {{ option.label }}
          </option>
        </select>
        <input v-model="filters.minScore" class="input score" type="number" min="0" max="100" placeholder="最低分" />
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
            <th>分数</th>
            <th>覆盖</th>
            <th>门槛</th>
            <th>证据</th>
            <th>引擎</th>
            <th>复核状态</th>
            <th>复核人</th>
            <th>创建时间</th>
            <th></th>
          </tr>
        </thead>
        <tbody>
          <tr v-for="row in items" :key="row.id">
            <td class="mono">{{ row.id }}</td>
            <td>{{ row.user_name || '—' }}</td>
            <td class="title">{{ row.job_title }}</td>
            <td>{{ row.score }}</td>
            <td>{{ percent(row.coverage) }}</td>
            <td>{{ percent(row.gate_score) }}</td>
            <td>{{ row.evidence_count }}</td>
            <td>{{ row.engine }}</td>
            <td><span class="pill" :class="pillClass(row.review_status)">{{ STATUS_TEXT[row.review_status] || row.review_status }}</span></td>
            <td>{{ row.reviewed_by || '—' }}</td>
            <td>{{ fmt(row.created_at) }}</td>
            <td><button class="btn btn--small" type="button" @click="openDetail(row.id)">详情</button></td>
          </tr>
          <tr v-if="!items.length && !listLoading">
            <td class="empty" colspan="12">没有匹配的匹配报告</td>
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
            <h2>匹配报告详情</h2>
            <small v-if="detail" class="mono">#{{ detail.id }}</small>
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
              <dt>分数</dt>
              <dd>{{ detail.score }}</dd>
            </div>
            <div>
              <dt>覆盖 / 门槛</dt>
              <dd>{{ percent(detail.coverage) }} / {{ percent(detail.gate_score) }}</dd>
            </div>
            <div>
              <dt>证据条数 / 引擎</dt>
              <dd>{{ detail.evidence_count }} / {{ detail.engine }}</dd>
            </div>
            <div>
              <dt>复核状态</dt>
              <dd><span class="pill" :class="pillClass(detail.review_status)">{{ STATUS_TEXT[detail.review_status] || detail.review_status }}</span></dd>
            </div>
            <div>
              <dt>复核人 / 时间</dt>
              <dd>{{ detail.reviewed_by || '—' }}<br />{{ fmt(detail.reviewed_at) }}</dd>
            </div>
            <div>
              <dt>创建时间</dt>
              <dd>{{ fmt(detail.created_at) }}</dd>
            </div>
            <div v-if="detail.review_note">
              <dt>复核备注</dt>
              <dd>{{ detail.review_note }}</dd>
            </div>
          </dl>

          <section class="ops">
            <h3>复核</h3>
            <input v-model.trim="noteInput" class="input note" type="text" maxlength="255" placeholder="复核备注（会写入审计）" />
            <div class="ops-row">
              <button
                v-if="can('match.review')"
                class="btn btn--primary"
                type="button"
                :disabled="actionBusy || detail.review_status === 'REVIEWED'"
                @click="review('REVIEWED')"
              >
                标记已复核
              </button>
              <button
                v-if="can('match.review')"
                class="btn btn--danger"
                type="button"
                :disabled="actionBusy || detail.review_status === 'FLAGGED'"
                @click="review('FLAGGED')"
              >
                标记异常
              </button>
              <button
                v-if="can('match.review')"
                class="btn"
                type="button"
                :disabled="actionBusy || detail.review_status === 'PENDING'"
                @click="review('PENDING')"
              >
                重置为待复核
              </button>
            </div>
            <p class="hint">复核状态与备注写入审计，复核历史从审计日志还原；不会修改报告分数本身。</p>
          </section>

          <section>
            <h3>复核历史</h3>
            <ul class="feed">
              <li v-for="event in detail.review_history || []" :key="event.id">
                <span class="mono">{{ fmt(event.at) }}</span>
                <span>{{ event.actor || '—' }} · {{ event.from_status || '—' }} → {{ event.to_status || '—' }}</span>
                <span v-if="event.note" class="note-text">{{ event.note }}</span>
              </li>
              <li v-if="!(detail.review_history || []).length" class="hint">暂无复核记录</li>
            </ul>
          </section>
        </template>
      </aside>
    </div>
  </div>
</template>

<style scoped>
.matches {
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

.input.score {
  width: 96px;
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
  max-width: 220px;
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
  width: 580px;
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

.ops {
  border: 1px solid var(--border);
  border-radius: var(--radius-card);
  padding: 14px;
}

.ops .note {
  width: 100%;
  margin-bottom: 10px;
}

.ops-row {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  margin-bottom: 8px;
}

.feed {
  display: grid;
  gap: 8px;
  margin: 0;
  padding: 0;
  list-style: none;
}

.feed li {
  display: flex;
  align-items: center;
  gap: 10px;
  flex-wrap: wrap;
  padding: 8px 10px;
  border: 1px solid var(--border);
  border-radius: var(--radius);
  font-size: 13px;
}

.note-text {
  color: var(--text-muted);
}
</style>