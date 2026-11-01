<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { can } from '../stores/auth'
import {
  approveDeletion,
  cancelDeletion,
  deliverExport,
  getDeletion,
  getExport,
  listDeletions,
  listExports,
  retryExport
} from '../api/requests'

/**
 * 数据工单：导出工单与删除工单两个页签。
 *
 * 导出：生成中/已生成/已交付/失败/过期；失败或过期可重试，已生成可标记交付。
 * 删除：7 天冷静期 → 到期后可批准清理（转入队列，由定时任务执行物理删除）。
 * 操作按钮按 request.process 权限显隐，后端仍会独立校验。
 */
const EXPORT_STATUS_TEXT = {
  PENDING: '排队中',
  RUNNING: '生成中',
  DONE: '已生成',
  DELIVERED: '已交付',
  FAILED: '失败',
  EXPIRED: '已过期'
}
const DELETION_STATUS_TEXT = {
  COOLING: '冷静期',
  PURGE_QUEUED: '待清理',
  PURGED: '已清理',
  CANCELED: '已取消'
}
const GREEN = ['DONE', 'DELIVERED', 'PURGED']
const RED = ['FAILED', 'EXPIRED', 'CANCELED']

const activeTab = ref('exports')
const exportState = reactive({ status: '', items: [], total: 0, nextCursor: null, loading: false, error: '' })
const deletionState = reactive({ status: '', items: [], total: 0, nextCursor: null, loading: false, error: '' })

const drawerOpen = ref(false)
const detailKind = ref('export')
const detail = ref(null)
const detailLoading = ref(false)
const detailError = ref('')
const actionBusy = ref(false)

const state = computed(() => (activeTab.value === 'exports' ? exportState : deletionState))
const statusText = computed(() => (activeTab.value === 'exports' ? EXPORT_STATUS_TEXT : DELETION_STATUS_TEXT))

function fmt(value) {
  if (!value) return '—'
  const date = new Date(value)
  return Number.isNaN(date.getTime()) ? value : date.toLocaleString('zh-CN', { hour12: false })
}

function pillClass(status) {
  if (GREEN.includes(status)) return 'pill--ok'
  if (RED.includes(status)) return 'pill--bad'
  return 'pill--wait'
}

async function loadFirstPage() {
  const target = state.value
  target.loading = true
  target.error = ''
  try {
    const page = activeTab.value === 'exports'
      ? await listExports({ status: target.status, limit: 20 })
      : await listDeletions({ status: target.status, limit: 20 })
    target.items = page.items || []
    target.total = page.total ?? 0
    target.nextCursor = page.next_cursor || null
  } catch (error) {
    target.error = error.message
  } finally {
    target.loading = false
  }
}

async function loadMore() {
  const target = state.value
  if (!target.nextCursor || target.loading) return
  target.loading = true
  try {
    const page = activeTab.value === 'exports'
      ? await listExports({ status: target.status, cursor: target.nextCursor, limit: 20 })
      : await listDeletions({ status: target.status, cursor: target.nextCursor, limit: 20 })
    target.items = target.items.concat(page.items || [])
    target.nextCursor = page.next_cursor || null
  } catch (error) {
    target.error = error.message
  } finally {
    target.loading = false
  }
}

function switchTab(tab) {
  if (activeTab.value === tab) return
  activeTab.value = tab
  const target = state.value
  if (!target.items.length) {
    loadFirstPage()
  }
}

function resetFilter() {
  state.value.status = ''
  loadFirstPage()
}

async function openDetail(kind, id) {
  drawerOpen.value = true
  detailKind.value = kind
  detail.value = null
  detailError.value = ''
  detailLoading.value = true
  try {
    detail.value = kind === 'export' ? await getExport(id) : await getDeletion(id)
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
    await action()
    const id = detail.value.id
    detail.value = detailKind.value === 'export' ? await getExport(id) : await getDeletion(id)
    await loadFirstPage()
    if (tip) window.alert(tip)
  } catch (error) {
    detailError.value = error.message
  } finally {
    actionBusy.value = false
  }
}

function doRetry() {
  runAction(() => retryExport(detail.value.id), '已重新排队，状态自动刷新。')
}

function doDeliver() {
  runAction(() => deliverExport(detail.value.id), '已标记为交付。')
}

function doApprove() {
  if (!window.confirm('批准后工单转入清理队列，定时任务会执行物理删除（不可恢复）。确认批准？')) return
  runAction(() => approveDeletion(detail.value.id), '已转入清理队列。')
}

function doCancel() {
  if (!window.confirm('撤销后工单关闭，账号恢复为正常状态。确认撤销该注销申请？')) return
  runAction(() => cancelDeletion(detail.value.id), '已撤销注销申请。')
}

/** 冷静期未结束时禁用批准按钮，避免必然的 409。 */
const coolingNotExpired = computed(() => {
  if (!detail.value || detailKind.value !== 'deletion') return false
  return detail.value.purge_at ? new Date(detail.value.purge_at).getTime() > Date.now() : true
})

onMounted(loadFirstPage)
</script>

<template>
  <div class="requests">
    <section class="card">
      <div class="tabs">
        <button
          class="tab"
          :class="{ 'tab--active': activeTab === 'exports' }"
          type="button"
          @click="switchTab('exports')"
        >
          导出工单
        </button>
        <button
          class="tab"
          :class="{ 'tab--active': activeTab === 'deletions' }"
          type="button"
          @click="switchTab('deletions')"
        >
          删除工单
        </button>
      </div>

      <div class="filters">
        <select v-if="activeTab === 'exports'" v-model="state.status" class="input">
          <option value="">全部状态</option>
          <option value="PENDING">排队中</option>
          <option value="RUNNING">生成中</option>
          <option value="DONE">已生成</option>
          <option value="DELIVERED">已交付</option>
          <option value="FAILED">失败</option>
          <option value="EXPIRED">已过期</option>
        </select>
        <select v-else v-model="state.status" class="input">
          <option value="">全部状态</option>
          <option value="COOLING">冷静期</option>
          <option value="PURGE_QUEUED">待清理</option>
          <option value="PURGED">已清理</option>
          <option value="CANCELED">已取消</option>
        </select>
        <button class="btn btn--primary" type="button" :disabled="state.loading" @click="loadFirstPage">查询</button>
        <button class="btn" type="button" :disabled="state.loading" @click="resetFilter">重置</button>
        <span class="total">共 {{ state.total }} 条</span>
      </div>

      <div v-if="state.error" class="alert">{{ state.error }}</div>

      <table class="grid">
        <thead v-if="activeTab === 'exports'">
          <tr>
            <th>ID</th>
            <th>用户</th>
            <th>格式</th>
            <th>状态</th>
            <th>经办管理员</th>
            <th>创建时间</th>
            <th>过期时间</th>
            <th>交付时间</th>
            <th></th>
          </tr>
        </thead>
        <thead v-else>
          <tr>
            <th>ID</th>
            <th>用户</th>
            <th>状态</th>
            <th>原因</th>
            <th>申请管理员</th>
            <th>冷静期至</th>
            <th>处理人</th>
            <th>创建时间</th>
            <th></th>
          </tr>
        </thead>
        <tbody v-if="activeTab === 'exports'">
          <tr v-for="row in exportState.items" :key="row.id">
            <td class="mono">{{ row.id }}</td>
            <td>{{ row.user_name || '已匿名用户' }}</td>
            <td>{{ row.format }}</td>
            <td><span class="pill" :class="pillClass(row.status)">{{ statusText[row.status] || row.status }}</span></td>
            <td>{{ row.requested_by_admin || '—' }}</td>
            <td>{{ fmt(row.created_at) }}</td>
            <td>{{ fmt(row.expires_at) }}</td>
            <td>{{ fmt(row.delivered_at) }}</td>
            <td><button class="btn btn--small" type="button" @click="openDetail('export', row.id)">详情</button></td>
          </tr>
          <tr v-if="!exportState.items.length && !exportState.loading">
            <td class="empty" colspan="9">没有导出工单</td>
          </tr>
        </tbody>
        <tbody v-else>
          <tr v-for="row in deletionState.items" :key="row.id">
            <td class="mono">{{ row.id }}</td>
            <td>{{ row.user_name || '已匿名用户' }}</td>
            <td><span class="pill" :class="pillClass(row.status)">{{ statusText[row.status] || row.status }}</span></td>
            <td>{{ row.reason || '—' }}</td>
            <td>{{ row.requested_by_admin || '—' }}</td>
            <td>{{ fmt(row.purge_at) }}</td>
            <td>{{ row.processed_by_admin || '—' }}</td>
            <td>{{ fmt(row.created_at) }}</td>
            <td><button class="btn btn--small" type="button" @click="openDetail('deletion', row.id)">详情</button></td>
          </tr>
          <tr v-if="!deletionState.items.length && !deletionState.loading">
            <td class="empty" colspan="9">没有删除工单</td>
          </tr>
        </tbody>
      </table>

      <div class="more">
        <button v-if="state.nextCursor" class="btn" type="button" :disabled="state.loading" @click="loadMore">
          {{ state.loading ? '加载中…' : '加载更多' }}
        </button>
        <span v-else-if="state.items.length" class="hint">已到末尾</span>
      </div>
    </section>

    <div v-if="drawerOpen" class="drawer-mask" @click.self="drawerOpen = false">
      <aside class="drawer">
        <header class="drawer-head">
          <div>
            <h2>{{ detailKind === 'export' ? '导出工单' : '删除工单' }}</h2>
            <small v-if="detail" class="mono">#{{ detail.id }}</small>
          </div>
          <button class="btn" type="button" @click="drawerOpen = false">关闭</button>
        </header>

        <p v-if="detailLoading" class="hint">加载中…</p>
        <div v-if="detailError" class="alert">{{ detailError }}</div>

        <template v-if="detail && detailKind === 'export'">
          <dl class="facts">
            <div>
              <dt>用户</dt>
              <dd>{{ detail.user_name || '已匿名用户' }}<template v-if="detail.user_id">（#{{ detail.user_id }}）</template></dd>
            </div>
            <div>
              <dt>状态</dt>
              <dd><span class="pill" :class="pillClass(detail.status)">{{ statusText[detail.status] || detail.status }}</span></dd>
            </div>
            <div>
              <dt>格式</dt>
              <dd>{{ detail.format }}</dd>
            </div>
            <div>
              <dt>经办管理员</dt>
              <dd>{{ detail.requested_by_admin || '—' }}</dd>
            </div>
            <div>
              <dt>创建时间</dt>
              <dd>{{ fmt(detail.created_at) }}</dd>
            </div>
            <div>
              <dt>过期 / 交付</dt>
              <dd>{{ fmt(detail.expires_at) }}<br />{{ fmt(detail.delivered_at) }}</dd>
            </div>
            <div v-if="detail.error_type">
              <dt>错误类型</dt>
              <dd class="mono">{{ detail.error_type }}</dd>
            </div>
          </dl>

          <section class="ops">
            <h3>操作</h3>
            <div class="ops-row">
              <button
                v-if="can('request.process')"
                class="btn"
                type="button"
                :disabled="actionBusy || !['FAILED', 'EXPIRED'].includes(detail.status)"
                @click="doRetry"
              >
                重试生成
              </button>
              <button
                v-if="can('request.process')"
                class="btn btn--primary"
                type="button"
                :disabled="actionBusy || detail.status !== 'DONE'"
                @click="doDeliver"
              >
                标记已交付
              </button>
            </div>
            <p class="hint">只有失败或过期的导出可以重试；只有文件已生成（已生成）的工单可以标记交付。</p>
          </section>
        </template>

        <template v-if="detail && detailKind === 'deletion'">
          <dl class="facts">
            <div>
              <dt>用户</dt>
              <dd>{{ detail.user_name || '已匿名用户' }}<template v-if="detail.user_id">（#{{ detail.user_id }}）</template></dd>
            </div>
            <div>
              <dt>状态</dt>
              <dd><span class="pill" :class="pillClass(detail.status)">{{ statusText[detail.status] || detail.status }}</span></dd>
            </div>
            <div>
              <dt>申请管理员</dt>
              <dd>{{ detail.requested_by_admin || '—' }}</dd>
            </div>
            <div>
              <dt>冷静期至</dt>
              <dd>{{ fmt(detail.purge_at) }}</dd>
            </div>
            <div>
              <dt>处理人 / 时间</dt>
              <dd>{{ detail.processed_by_admin || '—' }}<br />{{ fmt(detail.processed_at) }}</dd>
            </div>
            <div>
              <dt>创建时间</dt>
              <dd>{{ fmt(detail.created_at) }}</dd>
            </div>
            <div v-if="detail.reason">
              <dt>原因</dt>
              <dd>{{ detail.reason }}</dd>
            </div>
          </dl>

          <section class="ops">
            <h3>操作</h3>
            <div class="ops-row">
              <button
                v-if="can('request.process')"
                class="btn"
                type="button"
                :disabled="actionBusy || detail.status !== 'COOLING'"
                @click="doCancel"
              >
                撤销申请
              </button>
              <button
                v-if="can('request.process')"
                class="btn btn--danger"
                type="button"
                :disabled="actionBusy || detail.status !== 'COOLING' || coolingNotExpired"
                @click="doApprove"
              >
                批准清理
              </button>
            </div>
            <p class="hint">
              撤销只在冷静期内可用，账号会恢复为正常状态；批准只把工单转入清理队列，实际删除由定时任务执行；
              冷静期未结束时不可批准，已清理/已取消的工单不可再操作。
            </p>
          </section>
        </template>
      </aside>
    </div>
  </div>
</template>

<style scoped>
.requests {
  display: grid;
  gap: 16px;
}

.tabs {
  display: flex;
  gap: 4px;
  margin-bottom: 16px;
  border-bottom: 1px solid var(--border);
}

.tab {
  height: 36px;
  padding: 0 14px;
  border: none;
  border-bottom: 2px solid transparent;
  background: transparent;
  color: var(--text-muted);
}

.tab--active {
  color: var(--text);
  border-bottom-color: var(--brand);
  font-weight: 600;
}

.filters {
  display: flex;
  align-items: center;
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