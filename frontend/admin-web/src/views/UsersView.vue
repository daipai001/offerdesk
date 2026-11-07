<script setup>
import { onMounted, reactive, ref } from 'vue'
import { can } from '../stores/auth'
import AdminDrawer from '../components/AdminDrawer.vue'
import AdminPagination from '../components/AdminPagination.vue'
import { confirmAction, notifyInfo } from '../utils/feedback'
import { createDeletion, createExport, getUser, listUsers, updateUserStatus } from '../api/users'

/**
 * 用户管理。
 *
 * 一个列表 + 一个详情抽屉，筛选参数与后端 /admin/users 一一对应。
 * 操作按钮按权限码显隐（can()），但这只是体验层——后端拦截器仍会独立校验并拒绝。
 * 出参一律脱敏（openid_masked、计数、工单与审计元数据），页面不展示任何简历/JD 内容。
 */
const STATUS_OPTIONS = [
  { value: '', label: '全部状态' },
  { value: 'ACTIVE', label: '正常' },
  { value: 'DISABLED', label: '已禁用' },
  { value: 'PENDING_DELETE', label: '注销冷静期' },
  { value: 'DELETED', label: '已删除' }
]
const STATUS_TEXT = {
  ACTIVE: '正常',
  DISABLED: '已禁用',
  PENDING_DELETE: '注销冷静期',
  DELETED: '已删除'
}
const CONSENT_OPTIONS = [
  { value: '', label: '全部授权' },
  { value: 'EXTERNAL', label: '已同意外部解析' },
  { value: 'WECHAT', label: '已授权微信通知' }
]
const PAGE_SIZE = 20

const filters = reactive({ q: '', status: '', consent: '' })
const items = ref([])
const total = ref(0)
const page = ref(1)
const pageSize = ref(PAGE_SIZE)
const nextCursor = ref(null)
const listLoading = ref(false)
const listError = ref('')

const drawerOpen = ref(false)
const detail = ref(null)
const detailLoading = ref(false)
const detailError = ref('')
const reasonInput = ref('')
const actionBusy = ref(false)

function fmt(value) {
  if (!value) return '—'
  const date = new Date(value)
  return Number.isNaN(date.getTime()) ? value : date.toLocaleString('zh-CN', { hour12: false })
}

async function loadFirstPage() {
  listLoading.value = true
  listError.value = ''
  try {
    const result = await listUsers({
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
    const result = await listUsers({ ...filters, cursor: nextCursor.value, limit: PAGE_SIZE })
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
  filters.status = ''
  filters.consent = ''
  page.value = 1
  loadFirstPage()
}

async function openDetail(id) {
  drawerOpen.value = true
  detail.value = null
  detailError.value = ''
  reasonInput.value = ''
  detailLoading.value = true
  try {
    detail.value = await getUser(id)
  } catch (error) {
    detailError.value = error.message
  } finally {
    detailLoading.value = false
  }
}

function closeDrawer() {
  drawerOpen.value = false
  detail.value = null
}

/** 所有写操作共用的收尾：成功刷新详情与列表，失败把错误留在抽屉里。 */
async function runAction(action) {
  actionBusy.value = true
  detailError.value = ''
  try {
    await action()
    detail.value = await getUser(detail.value.id)
    await loadFirstPage()
  } catch (error) {
    detailError.value = error.message
  } finally {
    actionBusy.value = false
  }
}

async function toggleStatus() {
  const target = detail.value.status === 'DISABLED' ? 'ACTIVE' : 'DISABLED'
  if (target === 'DISABLED'
    && !(await confirmAction('确认禁用该用户？禁用后其小程序会话立即失效，直到被重新启用。', '禁用账号'))) {
    return
  }
  runAction(() => updateUserStatus(detail.value.id, target, reasonInput.value.trim() || undefined))
}

function createExportTicket() {
  runAction(async () => {
    const ticket = await createExport(detail.value.id, 'JSON')
    notifyInfo(`导出工单 #${ticket.id} 已创建（状态 ${ticket.status}），由「数据工单」模块交付。`)
  })
}

async function createDeletionTicket() {
  if (!(await confirmAction('删除工单进入 7 天冷静期：期间用户仍可登录并自行撤销，到期后由平台清理任务执行删除。确认创建？', '创建删除工单'))) {
    return
  }
  runAction(async () => {
    const ticket = await createDeletion(detail.value.id, reasonInput.value.trim() || undefined)
    notifyInfo(`删除工单 #${ticket.id} 已创建，冷静期结束时间：${fmt(ticket.purge_at)}`)
  })
}

onMounted(loadFirstPage)
</script>

<template>
  <div class="users">
    <section class="card">
      <form class="filters" @submit.prevent="loadFirstPage">
        <input v-model.trim="filters.q" class="input" type="search" placeholder="搜索昵称或 openid" />
        <select v-model="filters.status" class="input">
          <option v-for="option in STATUS_OPTIONS" :key="option.value" :value="option.value">
            {{ option.label }}
          </option>
        </select>
        <select v-model="filters.consent" class="input">
          <option v-for="option in CONSENT_OPTIONS" :key="option.value" :value="option.value">
            {{ option.label }}
          </option>
        </select>
        <button class="btn btn--primary" type="submit" :disabled="listLoading">查询</button>
        <button class="btn" type="button" :disabled="listLoading" @click="resetFilters">重置</button>
        <span class="total">共 {{ total }} 人</span>
      </form>

      <div v-if="listError" class="alert">{{ listError }}</div>

      <table class="grid">
        <thead>
          <tr>
            <th>ID</th>
            <th>昵称</th>
            <th>openid（脱敏）</th>
            <th>状态</th>
            <th>授权</th>
            <th class="num">岗位</th>
            <th class="num">投递</th>
            <th>创建时间</th>
            <th>最近活跃</th>
            <th></th>
          </tr>
        </thead>
        <tbody>
          <tr v-for="row in items" :key="row.id">
            <td class="mono">{{ row.id }}</td>
            <td>{{ row.name || '未设置昵称' }}</td>
            <td class="mono">{{ row.openid_masked || '—' }}</td>
            <td>
              <span class="pill" :class="`pill--${(row.status || '').toLowerCase()}`">
                {{ STATUS_TEXT[row.status] || row.status }}
              </span>
            </td>
            <td class="consent">
              <span v-if="row.external_parse_consent">外部解析</span>
              <span v-if="row.wechat_consent">微信通知</span>
              <span v-if="!row.external_parse_consent && !row.wechat_consent">—</span>
            </td>
            <td class="num">{{ row.jobs_count }}</td>
            <td class="num">{{ row.applications_count }}</td>
            <td>{{ fmt(row.created_at) }}</td>
            <td>{{ fmt(row.last_active_at) }}</td>
            <td>
              <button class="btn btn--small" type="button" @click="openDetail(row.id)">详情</button>
            </td>
          </tr>
          <tr v-if="!items.length && !listLoading">
            <td class="empty" colspan="10">没有匹配的用户</td>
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
      v-model="drawerOpen"
      title="用户详情"
      :subtitle="detail ? `ID ${detail.id} · ${detail.openid_masked || '—'}` : ''"
      @close="detail = null"
    >
      <div v-if="detailError" class="alert">{{ detailError }}</div>
      <p v-if="detailLoading" class="hint">加载中…</p>

      <template v-if="detail">
          <dl class="facts">
            <div>
              <dt>昵称</dt>
              <dd>{{ detail.name || '未设置昵称' }}</dd>
            </div>
            <div>
              <dt>状态</dt>
              <dd>
                <span class="pill" :class="`pill--${(detail.status || '').toLowerCase()}`">
                  {{ STATUS_TEXT[detail.status] || detail.status }}
                </span>
              </dd>
            </div>
            <div>
              <dt>岗位 / 投递 / 简历条目</dt>
              <dd>{{ detail.jobs_count }} / {{ detail.applications_count }} / {{ detail.resume_items_count }}</dd>
            </div>
            <div>
              <dt>外部解析授权</dt>
              <dd>{{ detail.external_parse_consent ? '已同意' : '未同意' }}</dd>
            </div>
            <div>
              <dt>微信通知授权</dt>
              <dd>{{ detail.wechat_consent ? '已授权' : '未授权' }}</dd>
            </div>
            <div>
              <dt>创建 / 最近活跃</dt>
              <dd>{{ fmt(detail.created_at) }}<br />{{ fmt(detail.last_active_at) }}</dd>
            </div>
            <div v-if="detail.pending_delete_at">
              <dt>注销冷静期结束</dt>
              <dd>{{ fmt(detail.pending_delete_at) }}</dd>
            </div>
            <div v-if="detail.disabled_reason">
              <dt>禁用原因</dt>
              <dd>{{ detail.disabled_reason }}</dd>
            </div>
          </dl>

          <section class="ops">
            <h3>操作</h3>
            <input
              v-model.trim="reasonInput"
              class="input"
              type="text"
              maxlength="128"
              placeholder="备注（禁用原因 / 删除原因，会写入审计）"
            />
            <div class="ops-row">
              <button
                v-if="can('user.status')"
                class="btn"
                :class="detail.status === 'DISABLED' ? 'btn--primary' : 'btn--danger'"
                type="button"
                :disabled="actionBusy || ['PENDING_DELETE', 'DELETED'].includes(detail.status)"
                @click="toggleStatus"
              >
                {{ detail.status === 'DISABLED' ? '启用账号' : '禁用账号' }}
              </button>
              <button
                v-if="can('user.export')"
                class="btn"
                type="button"
                :disabled="actionBusy"
                @click="createExportTicket"
              >
                创建导出工单
              </button>
              <button
                v-if="can('user.delete')"
                class="btn btn--danger"
                type="button"
                :disabled="actionBusy || ['PENDING_DELETE', 'DELETED'].includes(detail.status)"
                @click="createDeletionTicket"
              >
                创建删除工单
              </button>
            </div>
            <p class="hint">删除工单有 7 天冷静期，不允许提前清理；禁用/启用对注销流程中的用户不可用。</p>
          </section>

          <section>
            <h3>最近操作</h3>
            <p class="hint">管理端对这个用户的最近 5 条操作审计。</p>
            <ul class="feed">
              <li v-for="log in detail.recent_audit || []" :key="log.id">
                <span class="mono">{{ fmt(log.at) }}</span>
                <span>{{ log.actor }} · {{ log.action }} · {{ log.resource }}</span>
                <span class="pill" :class="log.result === 'SUCCESS' ? 'pill--active' : 'pill--disabled'">
                  {{ log.result }}
                </span>
              </li>
              <li v-if="!(detail.recent_audit || []).length" class="hint">这个用户还没有管理端操作记录。</li>
            </ul>
          </section>

          <section>
            <h3>数据工单</h3>
            <p class="hint">这个用户最近 10 条导出 / 删除工单。</p>
            <ul class="feed">
              <li v-for="ticket in detail.data_requests || []" :key="`${ticket.type}-${ticket.id}`">
                <span class="mono">{{ ticket.type }} #{{ ticket.id }}</span>
                <span>{{ ticket.status }}<template v-if="ticket.format"> · {{ ticket.format }}</template></span>
                <span class="hint">
                  {{ ticket.type === 'DELETION' ? `冷静期至 ${fmt(ticket.purge_at)}` : `创建于 ${fmt(ticket.created_at)}` }}
                </span>
              </li>
              <li v-if="!(detail.data_requests || []).length" class="hint">这个用户还没有导出或删除工单。</li>
            </ul>
          </section>
        </template>
    </AdminDrawer>
  </div>
</template>

<style scoped>
.users {
  display: grid;
  gap: 16px;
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

.input[type="search"] {
  flex: 1;
  min-width: 180px;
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

.grid .num {
  text-align: right;
}

.mono {
  font-family: ui-monospace, "SF Mono", Menlo, Consolas, monospace;
}

.consent {
  display: flex;
  gap: 6px;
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

.pill--active {
  background: var(--brand-soft);
  color: var(--brand);
}

.pill--disabled,
.pill--pending_delete {
  background: #fdecea;
  color: var(--danger);
}

.drawer-mask {
  position: fixed;
  inset: 0;
  background: rgba(16, 18, 22, 0.35);
  display: flex;
  justify-content: flex-end;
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
  margin: 10px 0 8px;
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
</style>