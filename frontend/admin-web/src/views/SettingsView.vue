<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { authState, can } from '../stores/auth'
import {
  createAdmin,
  deleteAdmin,
  getSettings,
  listAdmins,
  listRoles,
  patchSettings,
  resetAdminPassword,
  runSettingsAction,
  updateAdmin
} from '../api/settings'

/**
 * 系统设置。
 *
 * 三段式：功能开关 / 模型配置 / 保留策略，保存时整体提交（后端按节合并）。
 * 危险操作要求输入「确认执行」，且只做关闭类动作，恢复用普通保存打开开关。
 * 管理员与角色：读要 admin.read，写要 admin.manage；出参不含口令哈希。
 * 安全护栏由后端强制：不能操作自己、系统至少保留一个 ACTIVE 的 OPS_ADMIN。
 * MFA 后端已实现但界面暂不开放，需要时在后续版本加回「我的账号安全」入口。
 */
const FLAG_LABELS = [
  { key: 'externalParse', label: '外部解析', note: '关闭后所有解析强制走规则引擎' },
  { key: 'wechatPush', label: '微信推送', note: '关闭后停止发送订阅消息，站内待办照常生成' },
  { key: 'autoRetry', label: '自动重试', note: '关闭后失败解析不再自动重试，只能手动重试' },
  { key: 'purgeJob', label: '清理任务', note: '关闭后暂停注销到期清理与日志保留清理' },
  { key: 'manualReview', label: '人工复核', note: '关闭后新匹配报告自动放行，不进待复核队列' }
]

const form = reactive({
  flags: {
    externalParse: true,
    wechatPush: true,
    autoRetry: true,
    purgeJob: true,
    manualReview: true
  },
  model: {
    provider: '',
    region: '',
    dailyBudgetCny: 0,
    timeoutSeconds: 120,
    fallback: 'RULE'
  },
  retention: { auditDays: 730, analyzerDays: 30, backupDays: 30 }
})

const loading = ref(false)
const saving = ref(false)
const error = ref('')
const message = ref('')
const admins = ref([])
const adminsError = ref('')
const roles = ref([])
const adminModalOpen = ref(false)
const adminMode = ref('create')
const adminBusy = ref(false)
const adminError = ref('')
const adminMessage = ref('')
const adminForm = reactive({
  id: '',
  email: '',
  displayName: '',
  password: '',
  roles: [],
  status: 'ACTIVE'
})

/** 当前登录管理员 id（字符串），用于识别「自己那一行」。 */
const selfId = computed(() => authState.profile?.id || '')
const editingSelf = computed(() => adminMode.value === 'edit' && adminForm.id === selfId.value)

function fmt(value) {
  if (!value) return '—'
  const date = new Date(value)
  return Number.isNaN(date.getTime()) ? value : date.toLocaleString('zh-CN', { hour12: false })
}

async function load() {
  loading.value = true
  error.value = ''
  try {
    const data = await getSettings()
    Object.assign(form.flags, data.flags || {})
    Object.assign(form.model, data.model || {})
    Object.assign(form.retention, data.retention || {})
    if (can('admin.read')) {
      await loadAdmins()
      if (can('admin.manage')) {
        await loadRoles()
      }
    }
  } catch (err) {
    error.value = err.message
  } finally {
    loading.value = false
  }
}

async function loadAdmins() {
  adminsError.value = ''
  try {
    const data = await listAdmins()
    admins.value = data.items || []
  } catch (err) {
    adminsError.value = err.message
  }
}

async function loadRoles() {
  try {
    const data = await listRoles()
    roles.value = data.items || []
  } catch (err) {
    adminsError.value = err.message
  }
}

function isSelf(row) {
  return Boolean(selfId.value) && row.id === selfId.value
}

/** 与后端一致的口令复杂度校验，提前拦掉无谓请求。 */
function passwordIssue(password, email, displayName) {
  if (password.length < 12 || password.length > 72) {
    return '口令长度需在 12 到 72 个字符之间'
  }
  if (password !== password.trim()) {
    return '口令首尾不能有空白字符'
  }
  const classes = [/[A-Z]/, /[a-z]/, /[0-9]/, /[^A-Za-z0-9]/].filter((pattern) => pattern.test(password)).length
  if (classes < 3) {
    return '口令需包含大写字母 / 小写字母 / 数字 / 符号中的至少 3 类'
  }
  const lower = password.toLowerCase()
  if (lower === (email || '').toLowerCase() || lower === (displayName || '').toLowerCase()) {
    return '口令不能与邮箱或显示名相同'
  }
  return ''
}

function openCreateAdmin() {
  adminMode.value = 'create'
  adminForm.id = ''
  adminForm.email = ''
  adminForm.displayName = ''
  adminForm.password = ''
  adminForm.roles = []
  adminForm.status = 'ACTIVE'
  adminError.value = ''
  adminMessage.value = ''
  adminModalOpen.value = true
}

function openEditAdmin(row) {
  adminMode.value = 'edit'
  adminForm.id = row.id
  adminForm.email = row.email
  adminForm.displayName = row.display_name || ''
  adminForm.password = ''
  adminForm.roles = [...(row.roles || [])]
  adminForm.status = row.status || 'ACTIVE'
  adminError.value = ''
  adminMessage.value = ''
  adminModalOpen.value = true
}

async function saveAdmin() {
  adminError.value = ''
  const displayName = adminForm.displayName.trim()
  if (!displayName) {
    adminError.value = '请填写显示名'
    return
  }
  if (!adminForm.roles.length) {
    adminError.value = '至少选择一个角色'
    return
  }
  if (adminMode.value === 'create') {
    const email = adminForm.email.trim()
    if (!email) {
      adminError.value = '请填写邮箱'
      return
    }
    const issue = passwordIssue(adminForm.password, email, displayName)
    if (issue) {
      adminError.value = issue
      return
    }
  }
  adminBusy.value = true
  try {
    if (adminMode.value === 'create') {
      await createAdmin({
        email: adminForm.email.trim(),
        display_name: displayName,
        password: adminForm.password,
        roles: adminForm.roles
      })
      adminMessage.value = `管理员 ${adminForm.email.trim()} 已创建`
    } else {
      const patch = { display_name: displayName }
      // 「自己」这一行只允许改显示名：角色与状态由后端护栏兜底，前端直接不提交
      if (!editingSelf.value) {
        patch.roles = adminForm.roles
        patch.status = adminForm.status
      }
      await updateAdmin(adminForm.id, patch)
      adminMessage.value = `管理员 ${adminForm.email} 已更新`
    }
    adminModalOpen.value = false
    await loadAdmins()
  } catch (err) {
    adminError.value = err.message
  } finally {
    adminBusy.value = false
  }
}

async function askResetPassword(row) {
  const password = window.prompt(`为 ${row.email} 设置新口令\n（12–72 字符，大写/小写/数字/符号至少 3 类）`)
  if (password === null) return
  const issue = passwordIssue(password, row.email, row.display_name)
  if (issue) {
    adminError.value = issue
    return
  }
  adminError.value = ''
  adminMessage.value = ''
  try {
    await resetAdminPassword(row.id, password)
    adminMessage.value = `${row.email} 的口令已重置，失败计数与锁定已清空`
  } catch (err) {
    adminError.value = err.message
  }
}

async function removeAdmin(row) {
  if (!window.confirm(`删除管理员 ${row.email}？删除后该账号立即失效，历史审计仍保留。`)) return
  adminError.value = ''
  adminMessage.value = ''
  try {
    await deleteAdmin(row.id)
    adminMessage.value = `管理员 ${row.email} 已删除`
    await loadAdmins()
  } catch (err) {
    adminError.value = err.message
  }
}

async function save() {
  saving.value = true
  error.value = ''
  message.value = ''
  try {
    const data = await patchSettings({
      flags: { ...form.flags },
      model: {
        ...form.model,
        dailyBudgetCny: Number(form.model.dailyBudgetCny),
        timeoutSeconds: Number(form.model.timeoutSeconds)
      },
      retention: {
        auditDays: Number(form.retention.auditDays),
        analyzerDays: Number(form.retention.analyzerDays),
        backupDays: Number(form.retention.backupDays)
      }
    })
    Object.assign(form.flags, data.flags || {})
    Object.assign(form.model, data.model || {})
    Object.assign(form.retention, data.retention || {})
    message.value = '设置已保存'
  } catch (err) {
    error.value = err.message
  } finally {
    saving.value = false
  }
}

async function runAction(action, label) {
  const typed = window.prompt(`危险操作：${label}\n请输入「确认执行」以继续：`)
  if (typed === null) return
  error.value = ''
  message.value = ''
  try {
    const data = await runSettingsAction(action, typed)
    Object.assign(form.flags, data.flags || {})
    message.value = '操作已执行'
  } catch (err) {
    error.value = err.message
  }
}

const canUpdate = computed(() => can('settings.update'))

onMounted(load)
</script>

<template>
  <div class="settings">
    <div v-if="error" class="alert">{{ error }}</div>
    <div v-if="message" class="success">{{ message }}</div>
    <p v-if="loading" class="hint">加载中…</p>

    <section class="card">
      <header class="card-head">
        <div>
          <h2>功能开关</h2>
          <p class="hint">外部解析关闭后，所有解析切换为规则模式；清理任务关闭后暂停注销清理调度。</p>
        </div>
      </header>
      <div class="flags">
        <label v-for="item in FLAG_LABELS" :key="item.key" class="flag">
          <input v-model="form.flags[item.key]" type="checkbox" :disabled="!canUpdate" />
          <div>
            <strong>{{ item.label }}</strong>
            <small>{{ item.note }}</small>
          </div>
        </label>
      </div>
      <div class="danger">
        <span class="danger-label">危险操作</span>
        <button
          class="btn btn--danger"
          type="button"
          :disabled="!canUpdate"
          @click="runAction('DISABLE_EXTERNAL_PARSE', '全局关闭外部解析')"
        >
          全局关闭外部解析
        </button>
        <button
          class="btn btn--danger"
          type="button"
          :disabled="!canUpdate"
          @click="runAction('PAUSE_PURGE_JOB', '暂停清理任务')"
        >
          暂停清理任务
        </button>
      </div>
    </section>

    <section class="card">
      <h2>模型配置</h2>
      <div class="grid-form">
        <label class="field">
          <span>供应商</span>
          <input v-model.trim="form.model.provider" type="text" maxlength="64" :disabled="!canUpdate" />
        </label>
        <label class="field">
          <span>区域</span>
          <input v-model.trim="form.model.region" type="text" maxlength="64" :disabled="!canUpdate" />
        </label>
        <label class="field">
          <span>每日预算（元）</span>
          <input v-model.number="form.model.dailyBudgetCny" type="number" min="0" step="1" :disabled="!canUpdate" />
        </label>
        <label class="field">
          <span>超时（秒）</span>
          <input v-model.number="form.model.timeoutSeconds" type="number" min="1" max="600" :disabled="!canUpdate" />
        </label>
        <label class="field">
          <span>降级策略</span>
          <select v-model="form.model.fallback" :disabled="!canUpdate">
            <option value="RULE">RULE（切规则）</option>
            <option value="RETRY">RETRY（重试）</option>
          </select>
        </label>
      </div>
    </section>

    <section class="card">
      <h2>保留策略</h2>
      <p class="hint">
        审计与解析日志由清理任务每天按这里的天数物理删除过期记录；备份保留天数是运维参考值，
        应用不会自动删除备份文件。「清理任务」开关关闭时，这些清理一并暂停。
      </p>
      <div class="grid-form">
        <label class="field">
          <span>审计日志保留（天）</span>
          <input v-model.number="form.retention.auditDays" type="number" min="1" max="3650" :disabled="!canUpdate" />
        </label>
        <label class="field">
          <span>分析日志保留（天）</span>
          <input v-model.number="form.retention.analyzerDays" type="number" min="1" max="3650" :disabled="!canUpdate" />
        </label>
        <label class="field">
          <span>备份保留（天）</span>
          <input v-model.number="form.retention.backupDays" type="number" min="1" max="3650" :disabled="!canUpdate" />
        </label>
      </div>
      <div class="save-row">
        <button class="btn btn--primary" type="button" :disabled="saving || !canUpdate" @click="save">
          {{ saving ? '保存中…' : '保存设置' }}
        </button>
        <span class="hint">保存只提交本页的改动，后端按节合并写入并记审计。</span>
      </div>
    </section>

    <section class="card" v-if="can('admin.read')">
      <header class="card-head">
        <div>
          <h2>管理员与角色</h2>
          <p class="hint">
            系统始终保留至少一个 ACTIVE 的 OPS_ADMIN；不能修改自己的角色，也不能禁用或删除自己。
            口令只存哈希，接口与审计都不会回显。
          </p>
        </div>
        <button
          v-if="can('admin.manage')"
          class="btn btn--primary"
          type="button"
          @click="openCreateAdmin"
        >
          新建管理员
        </button>
      </header>
      <div v-if="adminsError" class="alert">{{ adminsError }}</div>
      <div v-if="adminError" class="alert">{{ adminError }}</div>
      <div v-if="adminMessage" class="success">{{ adminMessage }}</div>
      <table class="grid">
        <thead>
          <tr>
            <th>ID</th>
            <th>邮箱</th>
            <th>显示名</th>
            <th>状态</th>
            <th>角色</th>
            <th>MFA</th>
            <th>最近登录</th>
            <th>创建时间</th>
            <th v-if="can('admin.manage')"></th>
          </tr>
        </thead>
        <tbody>
          <tr v-for="row in admins" :key="row.id">
            <td class="mono">{{ row.id }}</td>
            <td>
              {{ row.email }}
              <span v-if="isSelf(row)" class="pill">自己</span>
            </td>
            <td>{{ row.display_name }}</td>
            <td>{{ row.status === 'ACTIVE' ? '正常' : '已禁用' }}</td>
            <td>{{ (row.roles || []).join(' / ') || '—' }}</td>
            <td>{{ row.mfa_enabled ? '已开启' : '未开启' }}</td>
            <td>{{ fmt(row.last_login_at) }}</td>
            <td>{{ fmt(row.created_at) }}</td>
            <td v-if="can('admin.manage')" class="actions">
              <button class="btn btn--small" type="button" @click="openEditAdmin(row)">编辑</button>
              <button class="btn btn--small" type="button" @click="askResetPassword(row)">重置口令</button>
              <button
                class="btn btn--small btn--danger"
                type="button"
                :disabled="isSelf(row)"
                :title="isSelf(row) ? '不能删除自己' : ''"
                @click="removeAdmin(row)"
              >
                删除
              </button>
            </td>
          </tr>
          <tr v-if="!admins.length">
            <td class="empty" colspan="9">暂无管理员</td>
          </tr>
        </tbody>
      </table>
    </section>

    <div v-if="adminModalOpen" class="modal-mask" @click.self="adminModalOpen = false">
      <div class="modal card">
        <header class="modal-head">
          <div>
            <h2>{{ adminMode === 'create' ? '新建管理员' : '编辑管理员' }}</h2>
            <small v-if="editingSelf">这是你自己的账号：只能修改显示名</small>
          </div>
          <button class="btn" type="button" @click="adminModalOpen = false">关闭</button>
        </header>

        <div v-if="adminError" class="alert">{{ adminError }}</div>

        <label class="field">
          <span>邮箱（创建后不可修改）</span>
          <input v-model.trim="adminForm.email" type="email" maxlength="255" :disabled="adminMode === 'edit'" />
        </label>
        <label class="field">
          <span>显示名</span>
          <input v-model.trim="adminForm.displayName" type="text" maxlength="64" />
        </label>
        <label v-if="adminMode === 'create'" class="field">
          <span>初始口令（12–72 字符，大写/小写/数字/符号至少 3 类）</span>
          <input v-model="adminForm.password" type="password" maxlength="72" autocomplete="new-password" />
        </label>
        <div class="field">
          <span>角色（多选，权限取并集）</span>
          <label v-for="role in roles" :key="role.code" class="role-option">
            <input v-model="adminForm.roles" type="checkbox" :value="role.code" :disabled="editingSelf" />
            <span>
              <strong>{{ role.name }}</strong>
              <small>{{ role.code }} · {{ role.permission_count }} 项权限 · {{ role.description || '—' }}</small>
            </span>
          </label>
        </div>
        <label v-if="adminMode === 'edit'" class="field">
          <span>状态</span>
          <select v-model="adminForm.status" :disabled="editingSelf">
            <option value="ACTIVE">正常</option>
            <option value="DISABLED">已禁用</option>
          </select>
        </label>
        <div class="modal-actions">
          <button class="btn btn--primary" type="button" :disabled="adminBusy" @click="saveAdmin">
            {{ adminBusy ? '保存中…' : '保存' }}
          </button>
        </div>
      </div>
    </div>
  </div>
</template>

<style scoped>
.settings {
  display: grid;
  gap: 16px;
  max-width: 980px;
}

h2 {
  margin: 0 0 6px;
  font-size: 15px;
}

.card-head {
  display: flex;
  justify-content: space-between;
  gap: 16px;
  margin-bottom: 12px;
}

.hint {
  margin: 0;
  color: var(--text-muted);
  font-size: 13px;
  line-height: 20px;
}

.success {
  padding: 10px 12px;
  border-radius: var(--radius);
  background: var(--brand-soft);
  color: var(--brand);
  font-size: 13px;
}

.flags {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 10px;
  margin-bottom: 16px;
}

.flag {
  display: flex;
  align-items: flex-start;
  gap: 10px;
  padding: 12px;
  border: 1px solid var(--border);
  border-radius: var(--radius);
}

.flag input {
  margin-top: 3px;
}

.flag div {
  display: grid;
  line-height: 18px;
}

.flag small {
  color: var(--text-muted);
  font-size: 12px;
}

.danger {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 8px;
  padding-top: 12px;
  border-top: 1px dashed var(--border);
}

.danger-label {
  color: var(--danger);
  font-size: 13px;
  margin-right: 4px;
}

.grid-form {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: 12px;
  margin-top: 12px;
}

.field {
  display: grid;
  gap: 6px;
}

.field span {
  color: var(--text-muted);
  font-size: 13px;
}

.field input,
.field select {
  height: 36px;
  padding: 0 10px;
  border: 1px solid var(--border);
  border-radius: var(--radius);
  background: var(--surface);
  color: var(--text);
}

.field input:focus,
.field select:focus {
  outline: none;
  border-color: var(--brand);
}

.save-row {
  display: flex;
  align-items: center;
  gap: 12px;
  margin-top: 16px;
}

.grid {
  width: 100%;
  border-collapse: collapse;
  margin-top: 12px;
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

.pill {
  display: inline-flex;
  align-items: center;
  height: 20px;
  padding: 0 7px;
  margin-left: 6px;
  border-radius: 999px;
  background: var(--brand-soft);
  color: var(--brand);
  font-size: 12px;
}

.actions {
  display: flex;
  gap: 6px;
}

.btn--small {
  height: 28px;
  padding: 0 10px;
  font-size: 13px;
}

.btn--small:disabled {
  opacity: 0.5;
  cursor: not-allowed;
}

.empty {
  color: var(--text-muted);
  text-align: center;
}

.role-option {
  display: flex;
  align-items: flex-start;
  gap: 8px;
  padding: 8px 10px;
  border: 1px solid var(--border);
  border-radius: var(--radius);
}

.role-option + .role-option {
  margin-top: 6px;
}

.role-option input {
  margin-top: 3px;
  height: auto;
}

.role-option div,
.role-option span {
  display: grid;
  gap: 2px;
  line-height: 18px;
}

.role-option small {
  color: var(--text-muted);
  font-size: 12px;
}

.field input:disabled,
.field select:disabled {
  background: var(--surface-muted);
  color: var(--text-muted);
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
  width: 560px;
  max-width: 92vw;
  max-height: 86vh;
  overflow: auto;
  display: grid;
  gap: 12px;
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

.modal-actions {
  display: flex;
  justify-content: flex-end;
}
</style>