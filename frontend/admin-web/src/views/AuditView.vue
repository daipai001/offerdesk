<script setup>
import { onMounted, reactive, ref } from 'vue'
import { can } from '../stores/auth'
import AdminDrawer from '../components/AdminDrawer.vue'
import AdminPagination from '../components/AdminPagination.vue'
import { exportAuditCsv, getAudit, listAudit } from '../api/audit'

/**
 * 审计日志。
 *
 * 只读页面：筛选、翻页、看 meta 原文、导出 CSV。
 * 日期筛选按后端约定解释为 UTC 日期；展示时用浏览器本地时区渲染。
 * 导出按钮受 audit.export 权限控制（前端只是体验层，后端仍会独立校验）。
 */
const RESULT_OPTIONS = [
  { value: '', label: '全部结果' },
  { value: 'SUCCESS', label: '成功' },
  { value: 'DENIED', label: '被拒绝' },
  { value: 'FAILED', label: '失败' }
]
const RESULT_TEXT = { SUCCESS: '成功', DENIED: '被拒绝', FAILED: '失败' }
const PAGE_SIZE = 20

const filters = reactive({ q: '', action: '', result: '', from: '', to: '' })
const items = ref([])
const total = ref(0)
const page = ref(1)
const pageSize = ref(PAGE_SIZE)
const nextCursor = ref(null)
const listLoading = ref(false)
const listError = ref('')
const exporting = ref(false)

const detailOpen = ref(false)
const detail = ref(null)
const detailLoading = ref(false)
const detailError = ref('')

function fmt(value) {
  if (!value) return '—'
  const date = new Date(value)
  return Number.isNaN(date.getTime()) ? value : date.toLocaleString('zh-CN', { hour12: false })
}

function metaText(meta) {
  return meta && Object.keys(meta).length ? JSON.stringify(meta, null, 2) : '—'
}

async function loadFirstPage() {
  listLoading.value = true
  listError.value = ''
  try {
    const result = await listAudit({
      ...filters,
      limit: pageSize.value,
      offset: (page.value - 1) * pageSize.value
    })
    items.value = result.items || []
    total.value = result.total ?? 0
    nextCursor.value = result.next_cursor || null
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
    const result = await listAudit({ ...filters, cursor: nextCursor.value, limit: PAGE_SIZE })
    items.value = items.value.concat(result.items || [])
    nextCursor.value = result.next_cursor || null
  } catch (error) {
    listError.value = error.message
  } finally {
    listLoading.value = false
  }
}

function onPageChange(value) {
  page.value = value
  loadFirstPage()
}

function onPageSizeChange(value) {
  pageSize.value = value
  page.value = 1
  loadFirstPage()
}

function resetFilters() {
  filters.q = ''
  filters.action = ''
  filters.result = ''
  filters.from = ''
  filters.to = ''
  page.value = 1
  loadFirstPage()
}

async function openDetail(id) {
  detailOpen.value = true
  detail.value = null
  detailError.value = ''
  detailLoading.value = true
  try {
    detail.value = await getAudit(id)
  } catch (error) {
    detailError.value = error.message
  } finally {
    detailLoading.value = false
  }
}

async function downloadCsv() {
  exporting.value = true
  listError.value = ''
  try {
    const { blob, fileName } = await exportAuditCsv(filters)
    const url = URL.createObjectURL(blob)
    const link = document.createElement('a')
    link.href = url
    link.download = fileName
    link.click()
    URL.revokeObjectURL(url)
    // 导出动作本身会写一条 AUDIT_EXPORT，刷新列表即可看到
    await loadFirstPage()
  } catch (error) {
    listError.value = error.message
  } finally {
    exporting.value = false
  }
}

onMounted(loadFirstPage)
</script>

<template>
  <div class="audit">
    <section class="card">
      <form class="filters" @submit.prevent="loadFirstPage">
        <input v-model.trim="filters.q" class="input grow" type="search" placeholder="搜索动作 / 资源 / request_id / IP" />
        <input v-model.trim="filters.action" class="input" type="text" placeholder="动作，如 USER_STATUS_UPDATE" />
        <select v-model="filters.result" class="input">
          <option v-for="option in RESULT_OPTIONS" :key="option.value" :value="option.value">
            {{ option.label }}
          </option>
        </select>
        <input v-model="filters.from" class="input" type="date" title="起始日期（UTC）" />
        <span class="dash">—</span>
        <input v-model="filters.to" class="input" type="date" title="结束日期（UTC）" />
        <button class="btn btn--primary" type="submit" :disabled="listLoading">查询</button>
        <button class="btn" type="button" :disabled="listLoading" @click="resetFilters">重置</button>
        <button
          v-if="can('audit.export')"
          class="btn"
          type="button"
          :disabled="exporting"
          @click="downloadCsv"
        >
          {{ exporting ? '导出中…' : '导出 CSV' }}
        </button>
        <span class="total">共 {{ total }} 条</span>
      </form>

      <div v-if="listError" class="alert">{{ listError }}</div>

      <table class="grid">
        <thead>
          <tr>
            <th>时间</th>
            <th>操作者</th>
            <th>角色</th>
            <th>动作</th>
            <th>资源</th>
            <th>结果</th>
            <th>IP</th>
            <th>request_id</th>
            <th></th>
          </tr>
        </thead>
        <tbody>
          <tr v-for="row in items" :key="row.id">
            <td>{{ fmt(row.at) }}</td>
            <td>{{ row.actor || '—' }}</td>
            <td>{{ row.role || '—' }}</td>
            <td class="mono">{{ row.action }}</td>
            <td class="mono">{{ row.resource }}</td>
            <td>
              <span class="pill" :class="`pill--${(row.result || '').toLowerCase()}`">
                {{ RESULT_TEXT[row.result] || row.result }}
              </span>
            </td>
            <td class="mono">{{ row.ip || '—' }}</td>
            <td class="mono">{{ row.request_id || '—' }}</td>
            <td>
              <button class="btn btn--small" type="button" @click="openDetail(row.id)">详情</button>
            </td>
          </tr>
          <tr v-if="!items.length && !listLoading">
            <td class="empty" colspan="9">没有匹配的审计记录</td>
          </tr>
        </tbody>
      </table>

      <AdminPagination
        :total="total"
        :page="page"
        :page-size="pageSize"
        @change="onPageChange"
        @size-change="onPageSizeChange"
      />
    </section>

    <AdminDrawer
      v-model="detailOpen"
      title="审计详情"
      :subtitle="detail ? `#${detail.id} · ${fmt(detail.at)}` : ''"
      @close="detail = null"
    >
      <p v-if="detailLoading" class="hint">加载中…</p>
      <div v-if="detailError" class="alert">{{ detailError }}</div>

      <template v-if="detail">
          <dl class="facts">
            <div>
              <dt>操作者 / 角色</dt>
              <dd>{{ detail.actor || '—' }} · {{ detail.role || '—' }}</dd>
            </div>
            <div>
              <dt>结果</dt>
              <dd>{{ RESULT_TEXT[detail.result] || detail.result }}</dd>
            </div>
            <div>
              <dt>动作</dt>
              <dd class="mono">{{ detail.action }}</dd>
            </div>
            <div>
              <dt>资源</dt>
              <dd class="mono">{{ detail.resource }}</dd>
            </div>
            <div>
              <dt>用户 ID</dt>
              <dd class="mono">{{ detail.user_id || '—' }}</dd>
            </div>
            <div>
              <dt>IP</dt>
              <dd class="mono">{{ detail.ip || '—' }}</dd>
            </div>
            <div>
              <dt>request_id</dt>
              <dd class="mono">{{ detail.request_id || '—' }}</dd>
            </div>
          </dl>
          <section>
            <h3>meta（脱敏摘要）</h3>
            <pre class="meta">{{ metaText(detail.meta) }}</pre>
          </section>
        </template>
    </AdminDrawer>
  </div>
</template>

<style scoped>
.audit {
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

.dash {
  color: var(--text-muted);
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

.pill--success {
  background: var(--brand-soft);
  color: var(--brand);
}

.pill--denied,
.pill--failed {
  background: #fdecea;
  color: var(--danger);
}

.modal-mask {
  position: fixed;
  inset: 0;
  display: flex;
  align-items: center;
  justify-content: center;
  background: rgba(16, 18, 22, 0.35);
  z-index: 20;
}

.modal {
  width: 640px;
  max-width: 92vw;
  max-height: 84vh;
  overflow: auto;
  display: grid;
  gap: 16px;
  align-content: start;
}

.modal-head {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 12px;
}

.modal-head h2 {
  margin: 0 0 4px;
  font-size: 16px;
}

.modal-head small {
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

.meta {
  margin: 0;
  padding: 12px;
  background: var(--surface-muted);
  border-radius: var(--radius);
  font-size: 12px;
  line-height: 18px;
  white-space: pre-wrap;
  word-break: break-all;
}
</style>