<script setup>
import { fmt } from '../utils/format'
import { computed, nextTick, onMounted, reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { authState, can, clearProfile, loadProfile } from '../stores/auth'
import { clearToken } from '../api/client'
import { confirmAction, notifySuccess, promptAction } from '../utils/feedback'
import {
  createAdmin,
  deleteAdmin,
  disableMfa,
  enableMfa,
  getBackups,
  getSettings,
  listAdmins,
  listRoles,
  patchSettings,
  resetAdminPassword,
  runBackupNow,
  runSettingsAction,
  setupMfa,
  updateAdmin
} from '../api/settings'

/**
 * 系统设置页。
 * 三段式：功能开关 / 模型配置 / 保留策略，保存时整体提交（后端按节合并）。
 * 危险操作要求输入「确认执行」，且只做关闭类动作，恢复用普通保存打开开关。
 * 管理员与角色：读要 admin.read，写要 admin.manage；出参不含口令哈希。
 * 安全护栏由后端强制：不能操作自己、系统至少保留一个 ACTIVE 的 OPS_ADMIN。
 * 「我的账号安全」支持绑定 / 关闭 TOTP MFA；关闭会吊销全部管理端会话。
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
    enabled: true,
    modelName: '',
    baseUrl: '',
    dailyBudgetCny: 200,
    timeoutSeconds: 20,
    fallback: 'RULE'
  },
  retention: { auditDays: 730, analyzerDays: 30, backupDays: 30 }
})

/** 当前生效的 AI 运行信息；模型/地址/密钥本身不会在 GET 里回传。 */
const runtime = reactive({
  aiEnabled: false,
  aiAvailable: false,
  model: '',
  baseUrl: '',
  apiKeyConfigured: false,
  apiKeySource: 'NONE'
})
const apiKey = ref('')
const clearApiKey = ref(false)
const keyMasked = ref(false)
const enabledSaving = ref(false)
const keyInputEl = ref(null)
const KEY_MASK = '************'

/** 有已配置密钥时显示固定长度的 * 号；聚焦输入框后再清空，允许输入新密钥。 */
function syncApiKeyField() {
  if (runtime.apiKeyConfigured && !clearApiKey.value) {
    apiKey.value = KEY_MASK
    keyMasked.value = true
  } else {
    apiKey.value = ''
    keyMasked.value = false
  }
}

async function beginKeyEdit() {
  if (keyMasked.value) {
    apiKey.value = ''
    keyMasked.value = false
    await nextTick()
    keyInputEl.value?.focus()
  }
}

function onKeyBlur() {
  if (runtime.apiKeyConfigured && !clearApiKey.value && !apiKey.value.trim()) {
    apiKey.value = KEY_MASK
    keyMasked.value = true
  }
}

function onClearApiKeyChange() {
  if (clearApiKey.value) {
    apiKey.value = ''
    keyMasked.value = false
  } else {
    syncApiKeyField()
  }
}

const loading = ref(false)
const saving = ref(false)
const error = ref('')
const message = ref('')
const backupBusy = ref(false)
const backupError = ref('')
const backups = ref([])
const offsiteEnabled = ref(false)
const mfaSetup = ref(null)
const mfaCode = ref('')
const mfaBusy = ref(false)
const mfaError = ref('')
const router = useRouter()
const mfaEnabled = computed(() => Boolean(authState.profile?.mfa_enabled))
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

async function load() {
  loading.value = true
  error.value = ''
  try {
    const data = await getSettings()
    Object.assign(form.flags, data.flags || {})
    Object.assign(form.model, data.model || {})
    Object.assign(runtime, data.runtime || {})
    Object.assign(form.retention, data.retention || {})
    clearApiKey.value = false
    syncApiKeyField()
    if (can('settings.read')) {
      await loadBackups()
    }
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

async function loadBackups() {
  backupError.value = ''
  try {
    const data = await getBackups()
    backups.value = data.files || []
    offsiteEnabled.value = Boolean(data.offsite_enabled)
  } catch (err) {
    backupError.value = err.message
  }
}

async function runBackup() {
  if (backupBusy.value) return
  backupBusy.value = true
  backupError.value = ''
  try {
    const data = await runBackupNow()
    backups.value = data.files || []
    offsiteEnabled.value = Boolean(data.offsite_enabled)
    notifySuccess('数据库备份已完成')
  } catch (err) {
    backupError.value = err.message
  } finally {
    backupBusy.value = false
  }
}

async function startMfaSetup() {
  mfaError.value = ''
  mfaBusy.value = true
  try {
    mfaSetup.value = await setupMfa()
    mfaCode.value = ''
  } catch (err) {
    mfaError.value = err.message
  } finally {
    mfaBusy.value = false
  }
}

async function confirmMfa() {
  if (!/^\d{6}$/.test(mfaCode.value.trim())) {
    mfaError.value = '请输入 6 位动态码'
    return
  }
  mfaBusy.value = true
  mfaError.value = ''
  try {
    await enableMfa(mfaCode.value.trim())
    await loadProfile(true)
    mfaSetup.value = null
    mfaCode.value = ''
    notifySuccess('MFA 已开启，下次登录需要输入动态码')
  } catch (err) {
    mfaError.value = err.message
  } finally {
    mfaBusy.value = false
  }
}

async function turnOffMfa() {
  const password = await promptAction(
    '关闭 MFA 会吊销当前账号的全部管理端会话，需要重新登录。请输入当前口令确认。',
    '关闭 MFA',
    { inputType: 'password', inputPlaceholder: '当前口令' }
  )
  if (password === null) return
  mfaBusy.value = true
  mfaError.value = ''
  try {
    await disableMfa(password)
    clearToken()
    clearProfile()
    await router.replace({ name: 'login' })
  } catch (err) {
    mfaError.value = err.message
  } finally {
    mfaBusy.value = false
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
  const password = await promptAction(
    `为 ${row.email} 设置新口令（12–72 字符，大写/小写/数字/符号至少 3 类）`,
    '重置管理员口令',
    {
      inputType: 'password',
      inputValidator: (value) => passwordIssue(value || '', row.email, row.display_name) || true
    }
  )
  if (password === null) return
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
  if (!(await confirmAction(`删除管理员 ${row.email}？删除后该账号立即失效，历史审计仍保留。`, '删除管理员'))) return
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
    const model = {
      enabled: Boolean(form.model.enabled),
      modelName: form.model.modelName,
      baseUrl: form.model.baseUrl,
      dailyBudgetCny: Number(form.model.dailyBudgetCny),
      timeoutSeconds: Number(form.model.timeoutSeconds),
      fallback: form.model.fallback
    }
    if (clearApiKey.value) {
      model.clearApiKey = true
    } else if (!keyMasked.value && apiKey.value.trim()) {
      model.apiKey = apiKey.value.trim()
    }
    const data = await patchSettings({
      flags: { ...form.flags },
      model,
      retention: {
        auditDays: Number(form.retention.auditDays),
        analyzerDays: Number(form.retention.analyzerDays),
        backupDays: Number(form.retention.backupDays)
      }
    })
    Object.assign(form.flags, data.flags || {})
    Object.assign(form.model, data.model || {})
    Object.assign(runtime, data.runtime || {})
    Object.assign(form.retention, data.retention || {})
    clearApiKey.value = false
    syncApiKeyField()
    message.value = '设置已保存'
  } catch (err) {
    error.value = err.message
  } finally {
    saving.value = false
  }
}

async function runAction(action, label) {
  const typed = await promptAction(
    `危险操作：${label}。请输入「确认执行」以继续：`,
    '危险操作确认',
    {
      inputPlaceholder: '确认执行',
      inputValidator: (value) => (value === '确认执行' ? true : '请输入「确认执行」')
    }
  )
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

const canUpdate = computed(() => can('settings.update') && mfaEnabled.value)
const runtimeStatus = computed(() => {
  if (enabledSaving.value) return { text: '保存中…', tone: 'muted' }
  if (!runtime.aiEnabled) return { text: '已停用', tone: 'muted' }
  if (!runtime.aiAvailable) return { text: '配置不完整', tone: 'warn' }
  return { text: '已配置', tone: 'ok' }
})
const keySourceText = computed(() => ({
  DATABASE: '数据库保存',
  ENVIRONMENT: '部署环境变量',
  NONE: '未配置'
}[runtime.apiKeySource] || '未配置'))
const apiKeyPlaceholder = computed(() => {
  if (keyMasked.value) return ''
  if (clearApiKey.value) return '将清除数据库密钥'
  if (runtime.apiKeyConfigured) return '输入新密钥；留空保留当前密钥'
  return '输入接口密钥'
})

/** AI 开关单独即时保存，避免出现“开关开了但状态没变”的错觉。 */
async function onAiEnabledChange(value) {
  if (!canUpdate.value || enabledSaving.value || saving.value) return
  enabledSaving.value = true
  error.value = ''
  message.value = ''
  try {
    const data = await patchSettings({ model: { enabled: value } })
    form.model.enabled = data.model?.enabled ?? value
    Object.assign(runtime, data.runtime || {})
    message.value = value ? 'AI 已启用' : 'AI 已停用'
  } catch (err) {
    form.model.enabled = !value
    error.value = err.message
  } finally {
    enabledSaving.value = false
  }
}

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
      <header class="card-head">
        <div>
          <h2>我的账号安全</h2>
          <p class="hint">
            MFA 使用 TOTP 动态码（Authenticator / 1Password 等），开启后登录需要二次验证。
          </p>
        </div>
        <span class="runtime-status" :class="mfaEnabled ? 'runtime-status--ok' : 'runtime-status--warn'">
          {{ mfaEnabled ? 'MFA 已开启' : 'MFA 未开启' }}
        </span>
      </header>

      <div v-if="mfaError" class="alert">{{ mfaError }}</div>

      <template v-if="!mfaEnabled">
        <p class="hint">开启后请妥善保存密钥；密钥只展示一次，丢失后需要管理员重置 MFA。</p>
        <button class="btn btn--primary" type="button" :disabled="mfaBusy" @click="startMfaSetup">
          {{ mfaBusy ? '生成中…' : '开启 MFA' }}
        </button>
        <div v-if="mfaSetup" class="mfa-setup">
          <p class="hint">在 Authenticator 中手动输入以下密钥：</p>
          <code class="mfa-secret">{{ mfaSetup.secret }}</code>
          <a class="mfa-link" :href="mfaSetup.otpauth_url">打开 otpauth 链接</a>
          <label class="field">
            <span>输入 6 位动态码确认</span>
            <input v-model="mfaCode" maxlength="6" inputmode="numeric" autocomplete="one-time-code" placeholder="000000" />
          </label>
          <button class="btn btn--primary" type="button" :disabled="mfaBusy" @click="confirmMfa">
            {{ mfaBusy ? '校验中…' : '确认开启' }}
          </button>
        </div>
      </template>

      <template v-else>
        <p class="hint">当前账号已开启 MFA。关闭会吊销全部管理端会话，并要求重新登录。</p>
        <button class="btn btn--danger" type="button" :disabled="mfaBusy" @click="turnOffMfa">
          {{ mfaBusy ? '处理中…' : '关闭 MFA' }}
        </button>
      </template>
    </section>

<section class="card">
      <header class="card-head">
        <div>
          <h2>模型配置</h2>
          <p class="hint">
            模型、接口地址和密钥可在这里修改；密钥保存后不会回显，页面只显示来源。
          </p>
        </div>
        <span class="runtime-status" :class="`runtime-status--${runtimeStatus.tone}`">
          {{ runtimeStatus.text }}
        </span>
      </header>

      <div class="switch-row">
        <div>
          <strong>启用 AI</strong>
          <p class="hint">
            关闭后所有 AI 调用立即失效，解析走规则引擎；开关切换会立即保存。
            未在页面保存过时使用部署环境 AI_ENABLED。
          </p>
        </div>
        <el-switch
          v-model="form.model.enabled"
          :disabled="!canUpdate || saving"
          :loading="enabledSaving"
          @change="onAiEnabledChange"
        />
      </div>

      <div class="grid-form">
        <label class="field">
          <span>模型</span>
          <input
            v-model.trim="form.model.modelName"
            type="text"
            maxlength="128"
            :placeholder="runtime.model || '例如 deepseek-chat'"
            :disabled="!canUpdate"
          />
          <small>留空则使用部署环境 AI_MODEL；当前生效：{{ runtime.model || '未配置' }}</small>
        </label>
        <label class="field">
          <span>接口地址</span>
          <input
            v-model.trim="form.model.baseUrl"
            type="text"
            maxlength="512"
            :placeholder="runtime.baseUrl || 'https://api.example.com/v1'"
            :disabled="!canUpdate"
          />
          <small>留空则使用部署环境 AI_BASE_URL；只支持 http/https。</small>
        </label>
        <label class="field">
          <span>接口密钥</span>
          <div class="key-row">
            <input
              ref="keyInputEl"
              v-model="apiKey"
              :type="keyMasked ? 'text' : 'password'"
              :readonly="keyMasked"
              maxlength="512"
              autocomplete="new-password"
              :placeholder="apiKeyPlaceholder"
              :disabled="!canUpdate || clearApiKey"
              @click="beginKeyEdit"
              @focus="beginKeyEdit"
              @blur="onKeyBlur"
            />
            <button v-if="keyMasked" class="btn btn--small" type="button" @click="beginKeyEdit">
              修改
            </button>
          </div>
          <small>已保存的密钥用 * 号隐式展示；点击「修改」输入新密钥，留空保留当前密钥。当前来源：{{ keySourceText }}</small>
        </label>
        <label class="field">
          <span>单次请求超时（秒）</span>
          <input v-model.number="form.model.timeoutSeconds" type="number" min="1" max="600" :disabled="!canUpdate" />
          <small>真实作用于 AI 连接与读取超时，范围 1–600 秒。</small>
        </label>
        <label class="field">
          <span>降级策略</span>
          <select v-model="form.model.fallback" :disabled="!canUpdate">
            <option value="RULE">RULE（直接切规则）</option>
            <option value="RETRY">RETRY（先重试一次）</option>
          </select>
          <small>RULE 失败后直接切规则引擎；RETRY 再试一次后才切规则引擎。</small>
        </label>
        <label class="field">
          <span>每日预算（元）</span>
          <input v-model.number="form.model.dailyBudgetCny" type="number" min="0" step="1" :disabled="!canUpdate" />
          <small>达到预算后 AI 自动回退规则；显式 LLM 会返回预算不足。0 表示不限制。</small>
        </label>
      </div>

      <label v-if="runtime.apiKeySource === 'DATABASE'" class="check-field">
        <input v-model="clearApiKey" type="checkbox" :disabled="!canUpdate" @change="onClearApiKeyChange" />
        <span>清除数据库中的密钥，改用部署环境变量 AI_API_KEY</span>
      </label>

      <p class="hint runtime-note">
        当前生效：{{ runtime.model || '未配置' }} · {{ runtime.baseUrl || '未配置' }} · 密钥来源：{{ keySourceText }}
      </p>
    </section>

    <section class="card">
      <h2>保留策略</h2>
      <p class="hint">
        审计与解析日志由清理任务每天按这里的天数物理删除过期记录；数据库每天 03:20 自动备份，并按备份保留天数清理旧文件。
        「清理任务」开关关闭时，这些清理一并暂停。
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
        <button class="btn btn--primary" type="button" :disabled="saving || enabledSaving || !canUpdate" @click="save">
          {{ saving ? '保存中…' : '保存设置' }}
        </button>
        <span class="hint">保存只提交本页的改动，后端按节合并写入并记审计。</span>
        <span v-if="can('settings.update') && !mfaEnabled" class="hint">
          高危保存需要先在上方「我的账号安全」绑定 MFA。
        </span>
      </div>
      <div class="backup-panel">
        <div class="backup-head">
          <div>
            <strong>数据库备份</strong>
            <p class="hint">每天 03:20 自动执行；保留 {{ form.retention.backupDays }} 天。{{ offsiteEnabled ? '异地 OSS 备份已启用。' : '当前仅本地备份。' }}</p>
          </div>
          <button class="btn" type="button" :disabled="backupBusy || !canUpdate" @click="runBackup">
            {{ backupBusy ? '备份中…' : '立即备份' }}
          </button>
        </div>
        <p v-if="backupError" class="alert">{{ backupError }}</p>
        <ul v-if="backups.length" class="backup-list">
          <li v-for="file in backups.slice(0, 5)" :key="file.file_name">
            <span class="mono">{{ file.file_name }}</span>
            <span class="hint">{{ (file.size / 1024 / 1024).toFixed(2) }} MB · {{ fmt(file.created_at) }}</span>
          </li>
        </ul>
        <p v-else class="hint">还没有备份文件。</p>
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

    <el-dialog
      v-model="adminModalOpen"
      :title="adminMode === 'create' ? '新建管理员' : '编辑管理员'"
      width="560px"
      destroy-on-close
    >
      <p v-if="editingSelf" class="hint">这是你自己的账号：只能修改显示名。</p>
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
      <template #footer>
        <el-button @click="adminModalOpen = false">取消</el-button>
        <el-button type="primary" :loading="adminBusy" @click="saveAdmin">保存</el-button>
      </template>
    </el-dialog>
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

.check-field {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-top: 12px;
  color: var(--text-muted);
  font-size: 13px;
}

.key-row {
  display: flex;
  gap: 8px;
}

.key-row input {
  flex: 1;
  min-width: 0;
}

.key-row .btn {
  height: 36px;
  white-space: nowrap;
}

.switch-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
  margin-top: 12px;
  padding: 12px 14px;
  border: 1px solid var(--border);
  border-radius: var(--radius);
  background: var(--surface-muted);
}

.switch-row strong {
  font-size: 13px;
}

.switch-row .hint {
  margin-top: 4px;
}

.runtime-note {
  margin-top: 8px;
}

.runtime-status {
  align-self: flex-start;
  padding: 3px 10px;
  border-radius: 999px;
  background: var(--surface-muted);
  color: var(--text-muted);
  font-size: 12px;
  white-space: nowrap;
}

.mfa-setup {
  display: grid;
  gap: 12px;
  margin-top: 14px;
  padding: 16px;
  border: 1px solid var(--border);
  border-radius: var(--radius);
  background: #fafbf9;
}

.mfa-secret {
  display: block;
  padding: 10px 12px;
  border-radius: 6px;
  background: #eef4ef;
  font-family: ui-monospace, 'SF Mono', Menlo, Consolas, monospace;
  font-size: 12px;
  word-break: break-all;
}

.mfa-link {
  color: var(--brand);
  font-size: 12px;
}

.backup-panel {
  display: grid;
  gap: 12px;
  margin-top: 18px;
  padding-top: 16px;
  border-top: 1px dashed var(--border);
}

.backup-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
}

.backup-list {
  display: grid;
  gap: 6px;
  margin: 0;
  padding: 0;
  list-style: none;
}

.backup-list li {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  padding: 6px 0;
  border-bottom: 1px solid var(--border);
  font-size: 12px;
}

.runtime-status--ok {
  background: var(--brand-soft);
  color: var(--brand);
}

.runtime-status--warn {
  background: #fff4e5;
  color: #b45309;
}

.field {
  display: grid;
  gap: 6px;
}

.field span {
  color: var(--text-muted);
  font-size: 13px;
}

.field small {
  color: var(--text-muted);
  font-size: 12px;
  line-height: 18px;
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