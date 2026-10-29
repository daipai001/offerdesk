<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { can } from '../stores/auth'
import {
  createRuleDraft,
  getRuleDiff,
  getRuleVersion,
  listRuleVersions,
  publishRuleVersion,
  rollbackRuleVersion,
  updateRuleDraft
} from '../api/rules'
import RuleRowsEditor from '../components/RuleRowsEditor.vue'

/**
 * 规则与词典：按类型管理规则版本。
 *
 * 同一类型同一时刻只有一个「已发布」版本；发布/回滚会自动归档旧版本，
 * 并把快照物化到规则表（发布后立即生效）。
 * 回滚不修改历史版本，而是复制目标版本生成一个新的发布版本。
 * 草稿支持行级编辑与 CSV 导入导出；提交仍是整份 schema v2 快照：
 * { schema_version: 2, rules: [ {...} ] }，由后端统一校验重名与长度。
 */
const TYPE_TABS = [
  { value: 'JOB_FAMILY', label: '岗位族规则' },
  { value: 'SKILL_ALIAS', label: '技能别名词典' }
]
const STATUS_TEXT = { DRAFT: '草稿', PUBLISHED: '已发布', ARCHIVED: '已归档' }
const STATUS_OPTIONS = [
  { value: '', label: '全部状态' },
  { value: 'DRAFT', label: '草稿' },
  { value: 'PUBLISHED', label: '已发布' },
  { value: 'ARCHIVED', label: '已归档' }
]

const activeType = ref('JOB_FAMILY')
const statusFilter = ref('')
const items = ref([])
const total = ref(0)
const loading = ref(false)
const error = ref('')
const message = ref('')

const createOpen = ref(false)
const draftForm = reactive({ version: '', note: '', rules: [] })
const creating = ref(false)

/** 新建草稿时先给一行空规则，避免编辑器一片空白。 */
function blankRow(type) {
  return type === 'JOB_FAMILY'
    ? { family: '', keywords: '', parent: '', enabled: true }
    : { alias: '', canonical: '', enabled: true }
}

/** 行级编辑 → 提交用的快照 rules（keywords 分号 → 数组，parent 空串 → null）。 */
function snapshotRules(type, rows) {
  return rows
    .map((row, index) => {
      if (type === 'JOB_FAMILY') {
        const family = (row.family || '').trim()
        const keywords = (row.keywords || '').trim()
        const parent = (row.parent || '').trim()
        if (!family && !keywords && !parent) return null
        if (!family) throw new Error(`第 ${index + 1} 行缺少岗位族`)
        return {
          family,
          parent: parent || null,
          keywords: keywords
            .split(/[;；,，]/)
            .map((keyword) => keyword.trim())
            .filter(Boolean),
          enabled: Boolean(row.enabled)
        }
      }
      const alias = (row.alias || '').trim()
      const canonical = (row.canonical || '').trim()
      if (!alias && !canonical) return null
      if (!alias || !canonical) throw new Error(`第 ${index + 1} 行需要同时填写别名和标准词`)
      return { alias, canonical, enabled: Boolean(row.enabled) }
    })
    .filter(Boolean)
}

/** 详情快照（对象数组）→ 编辑器行。 */
function rowsFromSnapshot(type, snapshot) {
  const rules = Array.isArray(snapshot?.rules) ? snapshot.rules : []
  return rules.map((rule) => {
    if (type === 'JOB_FAMILY') {
      return {
        family: rule.family || '',
        keywords: Array.isArray(rule.keywords) ? rule.keywords.join(';') : '',
        parent: rule.parent || '',
        enabled: rule.enabled !== false
      }
    }
    return { alias: rule.alias || '', canonical: rule.canonical || '', enabled: rule.enabled !== false }
  })
}

const drawerOpen = ref(false)
const detail = ref(null)
const diff = ref(null)
const detailLoading = ref(false)
const detailError = ref('')
const actionBusy = ref(false)

const editRows = ref([])
const editNote = ref('')
const editBusy = ref(false)
const editError = ref('')

const filteredItems = computed(() =>
  statusFilter.value ? items.value.filter((row) => row.status === statusFilter.value) : items.value)

const draftHint = computed(() => (activeType.value === 'JOB_FAMILY'
  ? '岗位族的关键词用分号分隔；family 用 技术/数据/产品/设计/运营/销售/其他 才会参与匹配。'
  : '每行一条别名映射，例如 JS → JavaScript；别名判重只做去空格与小写。'))

function fmt(value) {
  if (!value) return '—'
  const date = new Date(value)
  return Number.isNaN(date.getTime()) ? value : date.toLocaleString('zh-CN', { hour12: false })
}

function pillClass(status) {
  if (status === 'PUBLISHED') return 'pill--ok'
  if (status === 'ARCHIVED') return 'pill--muted'
  return 'pill--wait'
}

async function load() {
  loading.value = true
  error.value = ''
  try {
    const page = await listRuleVersions(activeType.value)
    items.value = page.items || []
    total.value = page.total ?? 0
  } catch (err) {
    error.value = err.message
  } finally {
    loading.value = false
  }
}

function switchType(type) {
  if (activeType.value === type) return
  activeType.value = type
  statusFilter.value = ''
  load()
}

function openCreate() {
  createOpen.value = true
  draftForm.version = ''
  draftForm.note = ''
  draftForm.rules = [blankRow(activeType.value)]
  error.value = ''
  message.value = ''
}

async function submitDraft() {
  if (creating.value) return
  if (!draftForm.version.trim()) {
    error.value = '请填写版本号'
    return
  }
  let rules
  try {
    rules = snapshotRules(activeType.value, draftForm.rules)
  } catch (err) {
    error.value = err.message
    return
  }
  creating.value = true
  error.value = ''
  message.value = ''
  try {
    const created = await createRuleDraft({
      type: activeType.value,
      version: draftForm.version.trim(),
      note: draftForm.note.trim() || undefined,
      snapshot: { schema_version: 2, rules }
    })
    createOpen.value = false
    message.value = `草稿 ${created.version} 已创建（${created.rule_count} 条规则）`
    await load()
  } catch (err) {
    error.value = err.message
  } finally {
    creating.value = false
  }
}

async function openDetail(id) {
  drawerOpen.value = true
  detail.value = null
  diff.value = null
  detailError.value = ''
  editError.value = ''
  editNote.value = ''
  editRows.value = []
  detailLoading.value = true
  try {
    const [version, diffData] = await Promise.all([getRuleVersion(id), getRuleDiff(id)])
    detail.value = version
    diff.value = diffData
    if (version.status === 'DRAFT') {
      editRows.value = rowsFromSnapshot(version.type, version.snapshot)
      editNote.value = version.note || ''
    }
  } catch (err) {
    detailError.value = err.message
  } finally {
    detailLoading.value = false
  }
}

/** 保存草稿：整份快照覆盖替换，后端仍按 DRAFT 状态与 schema 校验。 */
async function saveDraft() {
  if (!detail.value || detail.value.status !== 'DRAFT') return
  let rules
  try {
    rules = snapshotRules(detail.value.type, editRows.value)
  } catch (err) {
    editError.value = err.message
    return
  }
  editBusy.value = true
  editError.value = ''
  message.value = ''
  try {
    const updated = await updateRuleDraft(detail.value.id, {
      note: editNote.value.trim(),
      snapshot: { schema_version: 2, rules }
    })
    message.value = `草稿 ${updated.version} 已保存（${updated.rule_count} 条规则）`
    await load()
    await openDetail(updated.id)
  } catch (err) {
    editError.value = err.message
  } finally {
    editBusy.value = false
  }
}

async function runAction(action, confirmText, successText) {
  if (confirmText && !window.confirm(confirmText)) return
  actionBusy.value = true
  detailError.value = ''
  error.value = ''
  message.value = ''
  try {
    await action()
    const id = detail.value ? detail.value.id : null
    await load()
    if (id !== null) {
      await openDetail(id)
    }
    if (successText) message.value = successText
  } catch (err) {
    detailError.value = err.message
  } finally {
    actionBusy.value = false
  }
}

function doPublish(row) {
  const emptyHint = row.rule_count === 0
    ? '该版本没有任何规则，发布后会用空规则清空当前生效规则。\n'
    : ''
  return runAction(
    () => publishRuleVersion(row.id),
    `${emptyHint}发布版本 ${row.version}？同类型旧的发布版本会自动归档。`,
    `版本 ${row.version} 已发布`
  )
}

function doRollback(row) {
  return runAction(
    () => rollbackRuleVersion(row.id),
    `回滚到 ${row.version}？系统会复制该版本内容并生成一个新的发布版本（历史版本不修改）。`,
    `已回滚到 ${row.version}`
  )
}

function canRollback(row) {
  return can('rule.rollback') && row.status !== 'DRAFT' && row.status !== 'PUBLISHED'
}

onMounted(load)
</script>

<template>
  <div class="rules">
    <section class="card">
      <div class="tabs">
        <button
          v-for="tab in TYPE_TABS"
          :key="tab.value"
          class="tab"
          :class="{ 'tab--active': activeType === tab.value }"
          type="button"
          @click="switchType(tab.value)"
        >
          {{ tab.label }}
        </button>
        <span class="total">共 {{ total }} 个版本</span>
      </div>

      <div class="filters">
        <select v-model="statusFilter" class="input">
          <option v-for="option in STATUS_OPTIONS" :key="option.value" :value="option.value">
            {{ option.label }}
          </option>
        </select>
        <button v-if="can('rule.write')" class="btn btn--primary" type="button" @click="openCreate">
          新建草稿
        </button>
      </div>

      <div v-if="error" class="alert">{{ error }}</div>
      <div v-if="message" class="success">{{ message }}</div>

      <table class="grid">
        <thead>
          <tr>
            <th>版本</th>
            <th>状态</th>
            <th>规则数</th>
            <th>备注</th>
            <th>创建人</th>
            <th>发布时间</th>
            <th>更新时间</th>
            <th></th>
          </tr>
        </thead>
        <tbody>
          <tr v-for="row in filteredItems" :key="row.id">
            <td class="mono">{{ row.version }}</td>
            <td><span class="pill" :class="pillClass(row.status)">{{ STATUS_TEXT[row.status] || row.status }}</span></td>
            <td>{{ row.rule_count }}</td>
            <td class="note">{{ row.note || '—' }}</td>
            <td>{{ row.created_by || '—' }}</td>
            <td>{{ fmt(row.published_at) }}</td>
            <td>{{ fmt(row.updated_at) }}</td>
            <td class="actions">
              <button class="btn btn--small" type="button" @click="openDetail(row.id)">详情</button>
              <button
                v-if="can('rule.publish')"
                class="btn btn--small"
                type="button"
                :disabled="row.status !== 'DRAFT'"
                @click="doPublish(row)"
              >
                发布
              </button>
              <button
                v-if="can('rule.rollback')"
                class="btn btn--small"
                type="button"
                :disabled="!canRollback(row)"
                @click="doRollback(row)"
              >
                回滚
              </button>
            </td>
          </tr>
          <tr v-if="!filteredItems.length && !loading">
            <td class="empty" colspan="8">还没有规则版本，点「新建草稿」创建第一个</td>
          </tr>
        </tbody>
      </table>
    </section>

    <div v-if="createOpen" class="modal-mask" @click.self="createOpen = false">
      <div class="modal card">
        <header class="modal-head">
          <div>
            <h2>新建规则草稿</h2>
            <small>{{ activeType === 'JOB_FAMILY' ? '岗位族规则' : '技能别名词典' }}</small>
          </div>
          <button class="btn" type="button" @click="createOpen = false">关闭</button>
        </header>
        <div v-if="error" class="alert">{{ error }}</div>
        <label class="field">
          <span>版本号（最长 16 字，例如 v14）</span>
          <input v-model.trim="draftForm.version" type="text" maxlength="16" />
        </label>
        <label class="field">
          <span>备注（可选，最长 255 字）</span>
          <input v-model.trim="draftForm.note" type="text" maxlength="255" />
        </label>
        <div class="field">
          <span>{{ draftHint }}</span>
          <RuleRowsEditor
            v-model="draftForm.rules"
            :type="activeType"
            :title="draftForm.version || 'new'"
            @error="error = $event"
          />
        </div>
        <div class="modal-actions">
          <button class="btn btn--primary" type="button" :disabled="creating" @click="submitDraft">
            {{ creating ? '创建中…' : '创建草稿' }}
          </button>
        </div>
      </div>
    </div>

    <div v-if="drawerOpen" class="drawer-mask" @click.self="drawerOpen = false">
      <aside class="drawer">
        <header class="drawer-head">
          <div>
            <h2>规则版本详情</h2>
            <small v-if="detail" class="mono">{{ detail.version }} · #{{ detail.id }}</small>
          </div>
          <button class="btn" type="button" @click="drawerOpen = false">关闭</button>
        </header>

        <p v-if="detailLoading" class="hint">加载中…</p>
        <div v-if="detailError" class="alert">{{ detailError }}</div>

        <template v-if="detail">
          <dl class="facts">
            <div>
              <dt>类型 / 状态</dt>
              <dd>{{ detail.type }} · {{ STATUS_TEXT[detail.status] || detail.status }}</dd>
            </div>
            <div>
              <dt>规则数</dt>
              <dd>{{ detail.rule_count }}</dd>
            </div>
            <div>
              <dt>创建人</dt>
              <dd>{{ detail.created_by || '—' }}</dd>
            </div>
            <div>
              <dt>发布人 / 时间</dt>
              <dd>{{ detail.published_by || '—' }}<br />{{ fmt(detail.published_at) }}</dd>
            </div>
            <div>
              <dt>创建 / 更新时间</dt>
              <dd>{{ fmt(detail.created_at) }}<br />{{ fmt(detail.updated_at) }}</dd>
            </div>
            <div v-if="detail.note">
              <dt>备注</dt>
              <dd>{{ detail.note }}</dd>
            </div>
          </dl>

          <section v-if="detail.status === 'DRAFT' && can('rule.write')">
            <h3>编辑草稿（行级）</h3>
            <p class="hint">保存会整份替换草稿快照；已发布版本不可改，请新建草稿。CSV 导入会覆盖当前行。</p>
            <div v-if="editError" class="alert">{{ editError }}</div>
            <label class="field">
              <span>备注（可选，最长 255 字）</span>
              <input v-model.trim="editNote" type="text" maxlength="255" />
            </label>
            <div class="field">
              <RuleRowsEditor
                v-model="editRows"
                :type="detail.type"
                :title="detail.version"
                @error="editError = $event"
              />
            </div>
            <div class="modal-actions">
              <button class="btn btn--primary" type="button" :disabled="editBusy" @click="saveDraft">
                {{ editBusy ? '保存中…' : '保存草稿' }}
              </button>
            </div>
          </section>

          <section>
            <h3>相对上一版本的 diff</h3>
            <div class="diff">
              <div>
                <span class="diff-label diff-label--add">新增 {{ (diff?.added || []).length }}</span>
                <span v-for="rule in diff?.added || []" :key="`a-${rule}`" class="chip chip--add">{{ rule }}</span>
                <span v-if="!(diff?.added || []).length" class="hint">无</span>
              </div>
              <div>
                <span class="diff-label diff-label--remove">移除 {{ (diff?.removed || []).length }}</span>
                <span v-for="rule in diff?.removed || []" :key="`r-${rule}`" class="chip chip--remove">{{ rule }}</span>
                <span v-if="!(diff?.removed || []).length" class="hint">无</span>
              </div>
              <div>
                <span class="diff-label diff-label--change">变更 {{ (diff?.modified || []).length }}</span>
                <span v-for="rule in diff?.modified || []" :key="`m-${rule}`" class="chip chip--change">{{ rule }}</span>
                <span v-if="!(diff?.modified || []).length" class="hint">无</span>
              </div>
            </div>
          </section>

          <section>
            <h3>snapshot</h3>
            <pre class="snapshot">{{ detail.snapshot ? JSON.stringify(detail.snapshot, null, 2) : '（无快照）' }}</pre>
          </section>
        </template>
      </aside>
    </div>
  </div>
</template>

<style scoped>
.rules {
  display: grid;
  gap: 16px;
}

.tabs {
  display: flex;
  align-items: center;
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

.total {
  margin-left: auto;
  color: var(--text-muted);
  font-size: 13px;
  padding-bottom: 8px;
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

.success {
  padding: 10px 12px;
  border-radius: var(--radius);
  background: var(--brand-soft);
  color: var(--brand);
  font-size: 13px;
  margin-bottom: 12px;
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

.grid .note {
  max-width: 220px;
  overflow: hidden;
  text-overflow: ellipsis;
}

.actions {
  display: flex;
  gap: 6px;
}

.mono {
  font-family: ui-monospace, "SF Mono", Menlo, Consolas, monospace;
}

.empty {
  color: var(--text-muted);
  text-align: center;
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

.pill--wait {
  background: #fff4e0;
  color: #9a6400;
}

.pill--muted {
  background: var(--surface-muted);
  color: var(--text-muted);
}

.modal-mask,
.drawer-mask {
  position: fixed;
  inset: 0;
  background: rgba(16, 18, 22, 0.35);
  z-index: 20;
}

.modal-mask {
  display: flex;
  align-items: center;
  justify-content: center;
}

.drawer-mask {
  display: flex;
  justify-content: flex-end;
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

.drawer {
  width: 600px;
  max-width: 92vw;
  height: 100%;
  padding: 20px;
  background: var(--surface);
  overflow: auto;
  display: grid;
  gap: 16px;
  align-content: start;
}

.modal-head,
.drawer-head {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 12px;
}

.modal-head h2,
.drawer-head h2 {
  margin: 0 0 4px;
  font-size: 16px;
}

.modal-head small,
.drawer-head small {
  color: var(--text-muted);
}

.field {
  display: grid;
  gap: 6px;
}

.field span {
  color: var(--text-muted);
  font-size: 13px;
}

.field input {
  padding: 8px 10px;
  border: 1px solid var(--border);
  border-radius: var(--radius);
  background: var(--surface);
  color: var(--text);
  font: inherit;
  height: 36px;
}

.field input:focus {
  outline: none;
  border-color: var(--brand);
}

.modal-actions {
  display: flex;
  justify-content: flex-end;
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

.diff {
  display: grid;
  gap: 10px;
}

.diff > div {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
  align-items: center;
}

.diff-label {
  font-size: 12px;
  margin-right: 4px;
}

.diff-label--add {
  color: var(--brand);
}

.diff-label--remove {
  color: var(--danger);
}

.diff-label--change {
  color: #9a6400;
}

.chip {
  padding: 2px 8px;
  border-radius: 999px;
  font-size: 12px;
}

.chip--add {
  background: var(--brand-soft);
  color: var(--brand);
}

.chip--remove {
  background: #fdecea;
  color: var(--danger);
}

.chip--change {
  background: #fff4e0;
  color: #9a6400;
}

.snapshot {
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