<script setup>
import { computed, onBeforeUnmount, onMounted, reactive, ref, watch } from 'vue'
import { can } from '../stores/auth'
import { confirmAction } from '../utils/feedback'
import AdminPagination from '../components/AdminPagination.vue'
import {
  getCareerCapabilities,
  getCareerDirections,
  getCareerMetrics,
  getCareerTask,
  getJobCluster,
  listJobClusters,
  mergeCareerAlias,
  mergeJobCluster,
  splitJobCluster,
  startCareerExtractionRebuild,
  startCareerRebuild,
  updateCareerSample,
  updateJobCluster
} from '../api/career'

/**
 * 岗位能力库：去标识化公共样本的运营视图。
 * 列表按岗位标题簇聚合；详情优先展示标题簇观察统计，
 * 样本不足时后端自动按方向/职业大类/人工基线逐级兜底。
 */
const TIER_TEXT = { CORE: '核心', IMPORTANT: '重要', UNIQUE: '个别' }
const SOURCE_TEXT = { OBSERVED: '真实统计', BASELINE: '人工基线', NONE: '无' }
const SCOPE_TEXT = {
  CLUSTER: '岗位标题簇',
  DIRECTION: '细分方向',
  FAMILY: '职业大类',
  BASELINE: '人工基线',
  JOB_REFERENCE: '本次岗位参考'
}

const filters = reactive({
  q: '',
  family: '',
  direction: '',
  minSamples: 0,
  unclassified: false
})
const directions = ref([])
const capabilities = ref([])
const rows = ref([])
const total = ref(0)
const listCollapsed = ref(false)
const pageSize = 50
const offset = ref(0)
const currentPage = computed(() => Math.floor(offset.value / pageSize) + 1)
const loading = ref(false)
const error = ref('')
const message = ref('')
const rebuilding = ref(false)
const rebuildingExtractions = ref(false)
const detail = ref(null)
const detailLoading = ref(false)
const detailError = ref('')
const classification = reactive({ family: '', direction: '' })
const classificationSaving = ref(false)
const mergeTargetId = ref('')
const mergeTargetQuery = ref('')
const mergeTargetRows = ref([])
const mergeTargetLoading = ref(false)
const merging = ref(false)
const sampleSaving = ref('')
const selectedSampleIds = ref([])
const splitTitle = ref('')
const splitting = ref(false)
const aliasForm = reactive({ alias: '', targetCapabilityCode: '' })
const aliasSaving = ref(false)
const metrics = ref(null)
const metricsDays = ref(30)
const metricsLoading = ref(false)
const metricsError = ref('')

const familyOptions = computed(() => directions.value || [])
const directionOptions = computed(() => {
  const family = familyOptions.value.find((item) => item.code === filters.family)
  return family ? family.directions || [] : []
})
const editDirectionOptions = computed(() => {
  const family = familyOptions.value.find((item) => item.code === classification.family)
  return family ? family.directions || [] : []
})
const mergeTargets = computed(() => {
  const source = mergeTargetQuery.value.trim() ? mergeTargetRows.value : rows.value
  return source.filter((row) => detail.value && row.id !== detail.value.cluster.id)
})
const metricDaily = computed(() => {
  const rows = metrics.value?.daily || []
  const max = Math.max(1, ...rows.map(row => Number(row.page_views) || 0))
  return rows.slice(-14).map(row => ({
    ...row,
    width: Math.round(((Number(row.page_views) || 0) / max) * 100)
  }))
})
const sampleTotal = computed(() => rows.value.reduce((sum, row) => sum + (row.sample_count || 0), 0))
const observedTotal = computed(() => rows.value.filter((row) => row.sample_count >= 10).length)
const canManage = computed(() => can('career.manage'))

watch(
  () => filters.family,
  () => {
    filters.direction = ''
    reloadFirstPage()
  }
)

watch(
  () => filters.direction,
  () => reloadFirstPage()
)

watch(
  () => filters.unclassified,
  () => reloadFirstPage()
)

watch(
  () => classification.family,
  () => {
    if (!editDirectionOptions.value.some((item) => item.code === classification.direction)) {
      classification.direction = ''
    }
  }
)

onMounted(async () => {
  await loadDirections()
  await loadCapabilities()
  await load()
  await loadMetrics()
})

async function loadMetrics() {
  metricsLoading.value = true
  metricsError.value = ''
  try {
    metrics.value = await getCareerMetrics(metricsDays.value)
  } catch (err) {
    metricsError.value = err.message || '转化漏斗加载失败'
  } finally {
    metricsLoading.value = false
  }
}

async function loadCapabilities() {
  try {
    capabilities.value = await getCareerCapabilities()
  } catch (err) {
    error.value = err.message || '能力字典加载失败'
  }
}

async function loadDirections() {
  try {
    const data = await getCareerDirections()
    directions.value = data.families || []
  } catch (err) {
    error.value = err.message || '职业方向加载失败'
  }
}

async function load(options = {}) {
  const keepDetail = Boolean(options.keepDetail)
  loading.value = true
  error.value = ''
  if (!keepDetail) {
    detail.value = null
    detailError.value = ''
  }
  try {
    const data = await listJobClusters({
      q: filters.q.trim(),
      family: filters.family,
      direction: filters.direction,
      minSamples: Number(filters.minSamples) || 0,
      unclassified: filters.unclassified,
      limit: pageSize,
      offset: offset.value
    })
    rows.value = data.items || []
    total.value = data.total || 0
    if (!rows.value.length && offset.value > 0) {
      offset.value = Math.max(0, Math.floor((total.value - 1) / pageSize) * pageSize)
      return load({ keepDetail })
    }
  } catch (err) {
    error.value = err.message || '岗位能力库加载失败'
  } finally {
    loading.value = false
  }
}

function reloadFirstPage() {
  offset.value = 0
  load()
}

function onPageChange(value) {
  offset.value = (value - 1) * pageSize
  load()
}

function onPageSizeChange() {
  // 标题簇固定每页 50 条；Element 的分页大小选择保留在组件内，避免破坏统计口径。
  reloadFirstPage()
}

async function openDetail(row) {
  detailLoading.value = true
  detailError.value = ''
  detail.value = null
  try {
    detail.value = await getJobCluster(row.id)
    classification.family = detail.value.cluster.family_code || ''
    classification.direction = detail.value.cluster.direction_code || ''
    mergeTargetId.value = ''
    mergeTargetQuery.value = ''
    mergeTargetRows.value = []
    selectedSampleIds.value = []
    splitTitle.value = ''
  } catch (err) {
    detailError.value = err.message || '岗位标题簇详情加载失败'
  } finally {
    detailLoading.value = false
  }
}

async function rebuild() {
  if (!canManage.value || rebuilding.value) return
  const confirmed = await confirmAction(
    '重建会回填所有已解析岗位，并重新计算标题簇统计。\n' +
    '后台执行，不会阻塞当前页面；同一岗位不会重复计数。确定继续？'
  )
  if (!confirmed) return
  rebuilding.value = true
  message.value = ''
  try {
    const task = await startCareerRebuild()
    message.value = `重建任务已开始（${task.id}）…`
    await pollTask(task.id, '公共岗位库')
    await load()
    await loadMetrics()
  } catch (err) {
    error.value = err.message || '重建失败'
  } finally {
    rebuilding.value = false
  }
}

function resetFilters() {
  filters.q = ''
  filters.family = ''
  filters.direction = ''
  filters.minSamples = 0
  filters.unclassified = false
  reloadFirstPage()
}

async function rebuildExtractions() {
  if (!canManage.value || rebuildingExtractions.value) return
  rebuildingExtractions.value = true
  message.value = ''
  try {
    const task = await startCareerExtractionRebuild()
    message.value = `能力抽取重算已开始（${task.id}）…`
    await pollTask(task.id, '能力抽取')
  } catch (err) {
    error.value = err.message || '岗位能力抽取重算失败'
  } finally {
    rebuildingExtractions.value = false
  }
}

async function pollTask(taskId, label) {
  for (let attempt = 0; attempt < 600; attempt++) {
    const task = await getCareerTask(taskId)
    if (task.status === 'SUCCESS') {
      message.value = `${label}完成：${task.message}（${task.processed}/${task.total}）`
      return task
    }
    if (task.status === 'FAILED') {
      throw new Error(task.message || `${label}失败`)
    }
    const progress = task.total > 0 ? ` ${task.processed}/${task.total}` : ''
    message.value = `${label}执行中${progress}…`
    await new Promise((resolve) => setTimeout(resolve, 1000))
  }
  throw new Error(`${label}执行超时，请稍后在任务状态中确认`)
}

async function saveClassification() {
  if (!canManage.value || !detail.value || classificationSaving.value) return
  if (!classification.family) {
    error.value = '请选择职业大类'
    return
  }
  classificationSaving.value = true
  message.value = ''
  try {
    detail.value = await updateJobCluster(detail.value.cluster.id, {
      family_code: classification.family,
      direction_code: classification.direction || null
    })
    message.value = '分类已更新，该标题簇下的样本和统计已同步重算。'
    await load({ keepDetail: true })
  } catch (err) {
    error.value = err.message || '分类更新失败'
  } finally {
    classificationSaving.value = false
  }
}

async function toggleSample(sample) {
  if (!canManage.value || sampleSaving.value) return
  const status = sample.status === 'ACTIVE' ? 'EXCLUDED' : 'ACTIVE'
  sampleSaving.value = sample.id
  message.value = ''
  try {
    detail.value = await updateCareerSample(sample.id, status)
    message.value = status === 'EXCLUDED'
      ? '样本已排除，不再计入该标题簇统计。'
      : '样本已恢复，重新计入该标题簇统计。'
    await load({ keepDetail: true })
  } catch (err) {
    error.value = err.message || '样本状态更新失败'
  } finally {
    sampleSaving.value = ''
  }
}

let mergeSearchTimer = null

function onMergeTargetInput() {
  mergeTargetId.value = ''
  if (mergeSearchTimer) clearTimeout(mergeSearchTimer)
  const q = mergeTargetQuery.value.trim()
  if (!q) {
    mergeTargetRows.value = []
    return
  }
  mergeSearchTimer = setTimeout(searchMergeTargets, 260)
}

async function searchMergeTargets() {
  const q = mergeTargetQuery.value.trim()
  if (!q) return
  mergeTargetLoading.value = true
  try {
    const data = await listJobClusters({ q, limit: 20, offset: 0 })
    mergeTargetRows.value = (data.items || []).filter((row) =>
      !detail.value || row.id !== detail.value.cluster.id
    )
  } catch (err) {
    error.value = err.message || '目标标题簇搜索失败'
  } finally {
    mergeTargetLoading.value = false
  }
}

onBeforeUnmount(() => {
  if (mergeSearchTimer) clearTimeout(mergeSearchTimer)
})

async function mergeCluster() {
  if (!canManage.value || !detail.value || merging.value) return
  if (!mergeTargetId.value) {
    error.value = '请选择要合并到的目标标题簇'
    return
  }
  const target = mergeTargets.value.find((row) => String(row.id) === String(mergeTargetId.value))
  const confirmed = await confirmAction(
    `确定把「${detail.value.cluster.canonical_title}」合并到「${target ? target.canonical_title : mergeTargetId.value}」？\n` +
    '来源标题簇会被删除，样本和统计会并入目标标题簇。'
  )
  if (!confirmed) return
  merging.value = true
  message.value = ''
  try {
    detail.value = await mergeJobCluster(detail.value.cluster.id, mergeTargetId.value)
    mergeTargetId.value = ''
    mergeTargetQuery.value = ''
    mergeTargetRows.value = []
    message.value = '标题簇已合并，样本和统计已并入目标标题簇。'
    await load({ keepDetail: true })
  } catch (err) {
    error.value = err.message || '标题簇合并失败'
  } finally {
    merging.value = false
  }
}

function toggleSampleSelection(id) {
  if (selectedSampleIds.value.includes(id)) {
    selectedSampleIds.value = selectedSampleIds.value.filter(value => value !== id)
  } else {
    selectedSampleIds.value = [...selectedSampleIds.value, id]
  }
}

async function splitCluster() {
  if (!canManage.value || !detail.value || splitting.value) return
  if (!selectedSampleIds.value.length) {
    error.value = '请先勾选要拆分的样本'
    return
  }
  if (!splitTitle.value.trim()) {
    error.value = '请填写新标题'
    return
  }
  if (!(await confirmAction(
    `确定把选中的 ${selectedSampleIds.value.length} 个样本拆到「${splitTitle.value.trim()}」？`
  ))) {
    return
  }
  splitting.value = true
  message.value = ''
  try {
    detail.value = await splitJobCluster(detail.value.cluster.id,
      selectedSampleIds.value, splitTitle.value.trim())
    selectedSampleIds.value = []
    splitTitle.value = ''
    message.value = '样本已拆分到新的标题簇，统计已重算。'
    await load({ keepDetail: true })
  } catch (err) {
    error.value = err.message || '标题簇拆分失败'
  } finally {
    splitting.value = false
  }
}

async function saveAlias() {
  if (!canManage.value || aliasSaving.value) return
  if (!aliasForm.alias.trim() || !aliasForm.targetCapabilityCode) {
    error.value = '请填写别名并选择目标能力'
    return
  }
  aliasSaving.value = true
  message.value = ''
  try {
    const result = await mergeCareerAlias(aliasForm.alias.trim(), aliasForm.targetCapabilityCode)
    aliasForm.alias = ''
    message.value = `别名「${result.alias}」已映射到「${result.capability_name}」；点「重建统计」后应用到已有岗位。`
  } catch (err) {
    error.value = err.message || '能力别名保存失败'
  } finally {
    aliasSaving.value = false
  }
}

function fmtPercent(value) {
  if (value === null || value === undefined) return '—'
  return `${(Number(value) * 100).toFixed(1)}%`
}

function fmtTime(value) {
  if (!value) return '—'
  const date = new Date(value)
  return Number.isNaN(date.getTime())
    ? value
    : date.toLocaleString('zh-CN', { hour12: false, month: '2-digit', day: '2-digit', hour: '2-digit', minute: '2-digit' })
}

function clusterTone(row) {
  if (row.sample_count >= 10) return 'ready'
  if (row.sample_count > 0) return 'accumulating'
  return 'empty'
}

function capabilitySource(capability) {
  return SOURCE_TEXT[capability.source] || capability.source
}
</script>

<template>
  <div class="career">
    <section class="card hero">
      <div>
        <p class="kicker">Career market corpus</p>
        <h2>岗位能力库</h2>
        <p class="muted">
          只统计去标识化后的公共岗位样本，不包含用户 ID、原始 JD 或个人备注。
          同一岗位多用户导入只计 1 个样本。
        </p>
      </div>
      <div class="hero-stats">
        <div class="stat">
          <strong>{{ total }}</strong>
          <span>岗位标题簇</span>
        </div>
        <div class="stat">
          <strong>{{ sampleTotal }}</strong>
          <span>当前页去重样本</span>
        </div>
        <div class="stat">
          <strong>{{ observedTotal }}</strong>
          <span>达到 10 样本</span>
        </div>
        <button
          class="btn btn--primary"
          type="button"
          :disabled="!canManage || rebuilding"
          :title="canManage ? '回填所有已解析岗位并重算统计' : '需要 career.manage 权限'"
          @click="rebuild"
        >{{ rebuilding ? '重建中…' : '重建统计' }}</button>
        <button
          class="btn"
          type="button"
          :disabled="!canManage || rebuildingExtractions"
          :title="canManage ? '重算所有已解析岗位的私人能力抽取' : '需要 career.manage 权限'"
          @click="rebuildExtractions"
        >{{ rebuildingExtractions ? '重算中…' : '重算岗位能力' }}</button>
      </div>
    </section>

    <p v-if="message" class="notice notice--ok">{{ message }}</p>
    <p v-if="error" class="alert">{{ error }}</p>

    <section class="card filters">
      <div class="field">
        <label>岗位标题搜索</label>
        <input v-model="filters.q" type="search" placeholder="标题或标题簇 key" @keyup.enter="load" />
      </div>
      <div class="field">
        <label>职业大类</label>
        <select v-model="filters.family">
          <option value="">全部大类</option>
          <option v-for="family in familyOptions" :key="family.code" :value="family.code">
            {{ family.name }}
          </option>
        </select>
      </div>
      <div class="field">
        <label>细分方向</label>
        <select v-model="filters.direction" :disabled="!filters.family && !directionOptions.length">
          <option value="">全部方向</option>
          <option v-for="direction in directionOptions" :key="direction.code" :value="direction.code">
            {{ direction.name }}
          </option>
        </select>
      </div>
      <div class="field field--small">
        <label>最小样本量</label>
        <input v-model.number="filters.minSamples" type="number" min="0" step="1" />
      </div>
      <label class="check-field">
        <input v-model="filters.unclassified" type="checkbox" />
        <span>只看方向待确认</span>
      </label>
      <div class="filter-actions">
        <button class="btn btn--primary" type="button" @click="reloadFirstPage">查询</button>
        <button class="btn" type="button" @click="resetFilters">重置</button>
      </div>
    </section>

    <div class="layout-bar">
      <span class="muted small">
        {{ listCollapsed ? '岗位列表已收起，详情已占满整行' : '可收起左侧岗位列表，让详情使用整行宽度' }}
      </span>
      <button class="btn btn--small" type="button" @click="listCollapsed = !listCollapsed">
        {{ listCollapsed ? '展开列表 →' : '← 收起列表' }}
      </button>
    </div>

    <div class="layout" :class="{ 'layout--collapsed': listCollapsed }">
      <section class="card list-card" :class="{ 'list-card--collapsed': listCollapsed }">
        <div class="list-head">
          <h3>岗位标题簇</h3>
          <p class="muted">小于 10 个去重样本时，详情会标记为「数据积累中」并使用层级兜底。</p>
        </div>

        <div v-if="loading" class="empty">正在读取岗位能力库…</div>
        <div v-else-if="!rows.length" class="empty">没有符合条件的岗位标题簇。</div>
        <div v-else class="table-wrap">
          <table>
            <thead>
              <tr>
                <th>岗位标题</th>
                <th>职业大类 / 方向</th>
                <th class="num">去重岗位</th>
                <th class="num">核心</th>
                <th class="num">重要</th>
                <th>置信度</th>
                <th>最近更新</th>
              </tr>
            </thead>
            <tbody>
              <tr
                v-for="row in rows"
                :key="row.id"
                class="row"
                :class="{ active: detail?.cluster?.id === row.id }"
                @click="openDetail(row)"
              >
                <td>
                  <div class="cluster-title">{{ row.canonical_title }}</div>
                  <div class="cluster-id">#{{ row.id }}</div>
                </td>
                <td>
                  <div>{{ row.family_name || row.family_code }}</div>
                  <div class="muted">{{ row.direction_name || '方向待确认' }}</div>
                </td>
                <td class="num">
                  <span class="sample-pill" :class="clusterTone(row)">{{ row.sample_count }}</span>
                </td>
                <td class="num">{{ row.core_count }}</td>
                <td class="num">{{ row.important_count }}</td>
                <td>{{ fmtPercent(row.confidence) }}</td>
                <td class="muted">{{ fmtTime(row.last_seen_at) }}</td>
              </tr>
            </tbody>
          </table>
        </div>
        <div class="pager">
          <AdminPagination
            :total="total"
            :page="currentPage"
            :page-size="pageSize"
            :page-sizes="[50]"
            @change="onPageChange"
            @size-change="onPageSizeChange"
          />
        </div>
      </section>

      <aside class="card detail-card">
        <div v-if="detailLoading" class="empty">正在读取详情…</div>
        <p v-else-if="detailError" class="alert">{{ detailError }}</p>
        <div v-else-if="!detail" class="empty detail-empty">
          <strong>选择一个岗位标题簇</strong>
          <span>查看去重样本、核心/重要能力和真实频率。</span>
        </div>

        <template v-else>
          <div class="detail-head">
            <p class="kicker">Job title cluster</p>
            <h3>{{ detail.cluster.canonical_title }}</h3>
            <p class="muted">
              {{ detail.cluster.family_name }} · {{ detail.cluster.direction_name || '方向待确认' }}
            </p>
          </div>

          <div class="detail-stats">
            <div><strong>{{ detail.cluster.sample_count }}</strong><span>去重样本</span></div>
            <div><strong>{{ fmtPercent(detail.cluster.confidence) }}</strong><span>置信度</span></div>
            <div><strong>{{ detail.cluster.core_count }}</strong><span>核心能力</span></div>
            <div><strong>{{ detail.cluster.important_count }}</strong><span>重要能力</span></div>
          </div>

          <div class="classify-box">
            <p class="block-title">分类修正</p>
            <div class="classify-row">
              <select v-model="classification.family">
                <option value="">选择职业大类</option>
                <option v-for="family in familyOptions" :key="family.code" :value="family.code">
                  {{ family.name }}
                </option>
              </select>
              <select v-model="classification.direction">
                <option value="">方向待确认</option>
                <option v-for="direction in editDirectionOptions" :key="direction.code" :value="direction.code">
                  {{ direction.name }}
                </option>
              </select>
              <button
                class="btn btn--primary"
                type="button"
                :disabled="!canManage || classificationSaving"
                @click="saveClassification"
              >{{ classificationSaving ? '保存中…' : '保存分类' }}</button>
            </div>
            <p class="muted small">保存后会同步更新该标题簇下所有去标识化样本，并重算统计。</p>
          </div>

          <div class="merge-box">
            <p class="block-title">合并标题簇</p>
            <input
              v-model="mergeTargetQuery"
              class="merge-search"
              placeholder="先搜索目标标题簇，例如：Java 后端"
              @input="onMergeTargetInput"
            />
            <p v-if="mergeTargetLoading" class="muted small">正在搜索目标标题簇…</p>
            <div class="merge-row">
              <select v-model="mergeTargetId">
                <option value="">选择目标标题簇</option>
                <option v-for="target in mergeTargets" :key="target.id" :value="target.id">
                  {{ target.canonical_title }}（{{ target.direction_name || '方向待确认' }} · {{ target.sample_count }} 样本）
                </option>
              </select>
              <button
                class="btn btn--danger"
                type="button"
                :disabled="!canManage || merging || !mergeTargetId"
                @click="mergeCluster"
              >{{ merging ? '合并中…' : '合并' }}</button>
            </div>
            <p class="muted small">来源标题簇会被删除，样本并入目标标题簇；适合处理同一岗位的不同写法。</p>
          </div>

          <p class="mode-line">
            <span class="tag" :class="{ 'tag--muted': detail.capabilities.source !== 'OBSERVED' }">
              {{ SCOPE_TEXT[detail.capabilities.scope] || detail.capabilities.scope }}
            </span>
            <span class="muted">
              {{ detail.capabilities.source === 'OBSERVED'
                ? '使用真实岗位统计'
                : '样本不足或未命中，使用人工基线兜底' }}
            </span>
          </p>

          <div v-if="!detail.capabilities.capabilities.length" class="empty">
            这个标题簇还没有可用能力标签。
          </div>
          <div v-else class="cap-list">
            <div v-for="capability in detail.capabilities.capabilities" :key="capability.code" class="cap-row">
              <div class="cap-main">
                <strong>{{ capability.name }}</strong>
                <span class="tier" :class="'tier--' + capability.tier">{{ TIER_TEXT[capability.tier] || capability.tier }}</span>
                <span class="source" :class="{ baseline: capability.source === 'BASELINE' }">
                  {{ capabilitySource(capability) }}
                </span>
              </div>
              <div class="cap-metrics">
                <span v-if="capability.source === 'OBSERVED'">
                  出现 {{ capability.sample_count }} 个岗位 · 频率 {{ fmtPercent(capability.frequency) }}
                </span>
                <span v-else class="muted">基线补充，暂无真实频率</span>
              </div>
            </div>
          </div>

          <div class="sample-box">
            <div class="between">
              <p class="block-title">去标识化样本</p>
              <span class="muted small">{{ detail.samples.length }} 个</span>
            </div>
            <div v-if="!detail.samples.length" class="empty">还没有样本。</div>
            <div v-else class="sample-list">
              <div v-for="sample in detail.samples" :key="sample.id" class="sample-row">
                <input
                  class="sample-check"
                  type="checkbox"
                  :checked="selectedSampleIds.includes(sample.id)"
                  @change="toggleSampleSelection(sample.id)"
                />
                <div class="sample-main">
                  <div class="sample-title">{{ sample.normalized_title }}</div>
                  <div class="muted small">
                    {{ [sample.company, sample.city, sample.salary_range].filter(Boolean).join(' · ') || '无公司/城市信息' }}
                  </div>
                </div>
                <span class="sample-status" :class="{ excluded: sample.status !== 'ACTIVE' }">
                  {{ sample.status === 'ACTIVE' ? '有效' : '已排除' }}
                </span>
                <button
                  class="btn btn--small"
                  type="button"
                  :disabled="!canManage || sampleSaving === sample.id"
                  @click="toggleSample(sample)"
                >{{ sample.status === 'ACTIVE' ? '排除' : '恢复' }}</button>
              </div>
            </div>

            <div class="split-box">
              <p class="block-title">拆分标题簇</p>
              <div class="split-row">
                <input v-model="splitTitle" placeholder="新标题，例如：Java 后端开发工程师（支付方向）" />
                <button
                  class="btn btn--primary"
                  type="button"
                  :disabled="!canManage || splitting || !selectedSampleIds.length || !splitTitle.trim()"
                  @click="splitCluster"
                >{{ splitting ? '拆分中…' : '拆分' }}</button>
              </div>
              <p class="muted small">
                已选 {{ selectedSampleIds.length }} 个样本；拆分后样本进入新标题簇，原簇统计自动重算。
              </p>
            </div>
          </div>
        </template>
      </aside>
    </div>

    <section class="card metrics-card">
      <div class="between">
        <div>
          <p class="kicker">Career funnel</p>
          <h3>职业方向转化漏斗</h3>
          <p class="muted small">方向页打开 → 进入选岗 → 生成报告 → 定制优化 / 投递。</p>
        </div>
        <select v-model.number="metricsDays" class="metrics-days" @change="loadMetrics">
          <option :value="7">最近 7 天</option>
          <option :value="30">最近 30 天</option>
          <option :value="90">最近 90 天</option>
        </select>
      </div>

      <p v-if="metricsError" class="alert">{{ metricsError }}</p>
      <p v-else-if="metricsLoading" class="muted small">正在读取漏斗数据…</p>
      <template v-else-if="metrics">
        <div class="funnel-stats">
          <div><strong>{{ metrics.page_views }}</strong><span>页面打开 · {{ metrics.page_users }} 人</span></div>
          <div><strong>{{ metrics.picker_views }}</strong><span>进入选岗</span></div>
          <div><strong>{{ metrics.report_generates }}</strong><span>生成报告</span></div>
          <div><strong>{{ metrics.optimize_starts }}</strong><span>定制优化</span></div>
          <div><strong>{{ metrics.applications }}</strong><span>记录投递</span></div>
          <div><strong>{{ metrics.feedbacks }}</strong><span>方向反馈</span></div>
        </div>
        <div class="funnel-rates">
          <span>打开 → 选岗 {{ metrics.picker_rate }}%</span>
          <span>选岗 → 报告 {{ metrics.report_rate }}%</span>
          <span>报告 → 优化 {{ metrics.optimize_rate }}%</span>
          <span>报告 → 投递 {{ metrics.application_rate }}%</span>
        </div>

        <div v-if="metricDaily.length" class="daily-trend">
          <p class="block-title">按天趋势</p>
          <div v-for="item in metricDaily" :key="item.date" class="daily-row">
            <span class="daily-date">{{ item.date.slice(5) }}</span>
            <div class="daily-bar"><div class="daily-fill" :style="{ width: item.width + '%' }"></div></div>
            <span class="daily-meta">
              打开 {{ item.page_views }} · 报告 {{ item.reports }} · 投递 {{ item.applications }}
            </span>
          </div>
        </div>

        <div v-if="metrics.directions.length" class="table-wrap metrics-table-wrap">
          <table class="metrics-table">
            <thead>
              <tr>
                <th>方向</th>
                <th class="num">能力查看</th>
                <th class="num">选择方向</th>
                <th class="num">报告</th>
                <th class="num">投递</th>
                <th class="num">反馈</th>
              </tr>
            </thead>
            <tbody>
              <tr v-for="item in metrics.directions.slice(0, 12)" :key="item.direction_code">
                <td>{{ item.direction_name }}</td>
                <td class="num">{{ item.capability_views }}</td>
                <td class="num">{{ item.direction_selects }}</td>
                <td class="num">{{ item.reports }}</td>
                <td class="num">{{ item.applications }}</td>
                <td class="num">{{ item.feedbacks }}</td>
              </tr>
            </tbody>
          </table>
        </div>
        <p v-else class="muted small">还没有带方向的事件数据。</p>
      </template>
    </section>

    <section class="card alias-card">
      <div class="between">
        <div>
          <p class="kicker">Capability alias</p>
          <h3>能力别名修正</h3>
          <p class="muted small">
            把 JD 里的同义写法映射到标准能力。保存后点「重建统计」才会应用到已有岗位。
          </p>
        </div>
      </div>
      <div class="alias-row">
        <input v-model="aliasForm.alias" placeholder="别名，例如 SpringBoot、Vue3" />
        <select v-model="aliasForm.targetCapabilityCode">
          <option value="">选择标准能力</option>
          <option v-for="capability in capabilities" :key="capability.code" :value="capability.code">
            {{ capability.name }}（{{ capability.code }}）
          </option>
        </select>
        <button
          class="btn btn--primary"
          type="button"
          :disabled="!canManage || aliasSaving"
          @click="saveAlias"
        >{{ aliasSaving ? '保存中…' : '保存别名' }}</button>
      </div>
    </section>
  </div>
</template>

<style scoped>
.career {
  display: grid;
  gap: 16px;
}

.hero {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 28px;
}

.kicker {
  margin: 0 0 6px;
  color: var(--text-muted);
  font-size: 12px;
  letter-spacing: 0.12em;
  text-transform: uppercase;
}

h2,
h3 {
  margin: 0;
}

.hero h2 {
  font-size: 26px;
  line-height: 32px;
}

.muted {
  color: var(--text-muted);
}

.hero p.muted {
  max-width: 620px;
  margin: 8px 0 0;
}

.hero-stats {
  display: flex;
  align-items: flex-end;
  gap: 20px;
  flex-shrink: 0;
}

.stat {
  display: grid;
  gap: 2px;
  min-width: 68px;
}

.stat strong {
  font-size: 24px;
  line-height: 28px;
}

.stat span {
  color: var(--text-muted);
  font-size: 12px;
}

.notice {
  margin: 0;
  padding: 10px 12px;
  border-radius: var(--radius);
  font-size: 13px;
}

.notice--ok {
  background: var(--brand-soft);
  color: var(--brand);
}

.filters {
  display: flex;
  align-items: flex-end;
  gap: 14px;
  padding: 16px 20px;
}

.filters .field {
  flex: 1;
  margin-bottom: 0;
}

.filters .field--small {
  flex: 0 0 116px;
}

.check-field {
  display: flex;
  align-items: center;
  gap: 7px;
  height: 38px;
  padding: 0 10px;
  border: 1px solid var(--border);
  border-radius: var(--radius);
  color: var(--text-muted);
  font-size: 12px;
  white-space: nowrap;
}

.check-field input {
  accent-color: var(--brand);
}

.btn--small {
  height: 28px;
  padding: 0 10px;
  font-size: 12px;
}

.filters select {
  height: 38px;
  padding: 0 10px;
  border: 1px solid var(--border);
  border-radius: var(--radius);
  background: var(--surface);
  color: var(--text);
}

.filter-actions {
  display: flex;
  gap: 8px;
  padding-bottom: 0;
}

.layout-bar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  padding: 2px 2px 0;
}

.layout {
  display: flex;
  gap: 20px;
  align-items: stretch;
  transition: gap 0.28s ease;
}

.layout--collapsed {
  gap: 0;
}

.list-card {
  flex: 1 1 0;
  min-width: 0;
  padding: 0;
  overflow: hidden;
  display: flex;
  flex-direction: column;
  transition: flex-grow 0.28s ease, opacity 0.2s ease, transform 0.28s ease, border-color 0.2s ease;
}

.list-card--collapsed {
  flex-grow: 0;
  opacity: 0;
  transform: translateX(-24px);
  pointer-events: none;
  border-color: transparent;
}

.detail-card {
  flex: 0 0 390px;
  min-width: 0;
  transition: flex-grow 0.28s ease, flex-basis 0.28s ease;
}

.layout--collapsed > .detail-card {
  flex-grow: 1;
  flex-basis: 0;
  position: static;
  height: auto;
  max-height: none;
  overflow: visible;
}

.layout--collapsed .cap-list {
  grid-template-columns: repeat(auto-fill, minmax(320px, 1fr));
  gap: 0 28px;
}

.layout--collapsed .cap-row {
  padding: 12px 0;
}

.layout--collapsed .sample-list {
  grid-template-columns: repeat(auto-fill, minmax(340px, 1fr));
}

.layout > * {
  min-width: 0;
  height: clamp(540px, calc(100vh - 190px), 780px);
}

.list-head {
  padding: 20px 24px 16px;
  border-bottom: 1px solid var(--border);
}

.list-head p {
  margin: 6px 0 0;
  font-size: 12px;
}

.table-wrap {
  flex: 1;
  min-height: 0;
  overflow: auto;
}

table {
  width: 100%;
  border-collapse: collapse;
  font-size: 13px;
}

th,
td {
  padding: 14px 18px;
  border-bottom: 1px solid var(--border);
  text-align: left;
  vertical-align: middle;
}

th {
  background: var(--surface-muted);
  color: var(--text-muted);
  font-weight: 500;
  white-space: nowrap;
}

th.num,
td.num {
  text-align: right;
}

.row {
  cursor: pointer;
}

.row:hover {
  background: #fafbfc;
}

.row.active {
  background: var(--brand-soft);
}

.cluster-title {
  font-weight: 600;
}

.cluster-id {
  margin-top: 2px;
  color: var(--text-muted);
  font-size: 11px;
}

.sample-pill {
  display: inline-flex;
  min-width: 26px;
  height: 22px;
  padding: 0 7px;
  align-items: center;
  justify-content: center;
  border-radius: 999px;
  font-weight: 600;
}

.sample-pill.ready {
  background: var(--brand-soft);
  color: var(--brand);
}

.sample-pill.accumulating {
  background: #fff4e5;
  color: #a15c00;
}

.sample-pill.empty {
  background: var(--surface-muted);
  color: var(--text-muted);
}

.empty {
  padding: 28px 20px;
  color: var(--text-muted);
  font-size: 13px;
}

.detail-card {
  position: sticky;
  top: 16px;
  min-height: 0;
  max-height: none;
  overflow-y: auto;
  overscroll-behavior: contain;
}

.detail-empty {
  display: grid;
  gap: 6px;
}

.detail-head h3 {
  font-size: 19px;
  line-height: 26px;
}

.detail-head p {
  margin: 6px 0 0;
}

.detail-stats {
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  gap: 8px;
  margin: 18px 0;
}

.detail-stats div {
  display: grid;
  gap: 2px;
  padding: 10px;
  border-radius: var(--radius);
  background: var(--surface-muted);
}

.detail-stats strong {
  font-size: 17px;
}

.detail-stats span {
  color: var(--text-muted);
  font-size: 11px;
}

.mode-line {
  display: flex;
  align-items: center;
  gap: 8px;
  margin: 0 0 12px;
  font-size: 12px;
}

.tag--muted {
  background: var(--surface-muted);
  color: var(--text-muted);
}

.cap-list {
  display: grid;
  gap: 2px;
}

.cap-row {
  padding: 11px 0;
  border-bottom: 1px solid var(--border);
}

.cap-row:last-child {
  border-bottom: 0;
}

.cap-main {
  display: flex;
  align-items: center;
  gap: 8px;
}

.tier {
  display: inline-flex;
  height: 20px;
  padding: 0 7px;
  align-items: center;
  border-radius: 999px;
  background: var(--surface-muted);
  color: var(--text-muted);
  font-size: 11px;
}

.tier--CORE {
  background: var(--brand-soft);
  color: var(--brand);
}

.tier--IMPORTANT {
  background: #eef2ff;
  color: #3b4fb8;
}

.source {
  color: var(--text-muted);
  font-size: 11px;
}

.source.baseline {
  color: #a15c00;
}

.cap-metrics {
  margin-top: 4px;
  color: var(--text-muted);
  font-size: 12px;
}

.block-title {
  margin: 0;
  color: var(--text);
  font-size: 13px;
  font-weight: 600;
}

.small {
  font-size: 11px;
}

.classify-box,
.sample-box {
  margin-top: 18px;
  padding-top: 16px;
  border-top: 1px solid var(--border);
}

.classify-row {
  display: flex;
  gap: 8px;
  margin: 10px 0 8px;
}

.classify-row select {
  flex: 1;
  min-width: 0;
  height: 34px;
  padding: 0 8px;
  border: 1px solid var(--border);
  border-radius: var(--radius);
  background: var(--surface);
  color: var(--text);
}

.merge-box {
  margin-top: 18px;
  padding-top: 16px;
  border-top: 1px solid var(--border);
}

.merge-row {
  display: flex;
  gap: 8px;
  margin: 10px 0 8px;
}

.merge-row select {
  flex: 1;
  min-width: 0;
  height: 34px;
  padding: 0 8px;
  border: 1px solid var(--border);
  border-radius: var(--radius);
  background: var(--surface);
  color: var(--text);
}

.sample-list {
  display: grid;
  gap: 8px;
  margin-top: 10px;
}

.sample-row {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 10px;
  border: 1px solid var(--border);
  border-radius: var(--radius);
}

.sample-check {
  flex-shrink: 0;
  accent-color: var(--brand);
}

.sample-main {
  flex: 1;
  min-width: 0;
}

.sample-title {
  overflow: hidden;
  font-size: 13px;
  font-weight: 600;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.sample-status {
  flex-shrink: 0;
  color: var(--brand);
  font-size: 11px;
}

.sample-status.excluded {
  color: var(--danger);
}

.split-box {
  margin-top: 16px;
  padding: 12px;
  border: 1px dashed var(--border);
  border-radius: var(--radius);
}

.split-row {
  display: flex;
  gap: 8px;
  margin: 10px 0 8px;
}

.split-row input {
  flex: 1;
  min-width: 0;
  height: 34px;
  padding: 0 10px;
  border: 1px solid var(--border);
  border-radius: var(--radius);
  background: var(--surface);
  color: var(--text);
}

.alias-card {
  display: grid;
  gap: 14px;
}

.metrics-card {
  display: grid;
  gap: 14px;
}

.metrics-card h3 {
  margin: 2px 0 0;
  font-size: 17px;
}

.metrics-days {
  height: 34px;
  padding: 0 10px;
  border: 1px solid var(--border);
  border-radius: var(--radius);
  background: var(--surface);
  color: var(--text);
}

.funnel-stats {
  display: grid;
  grid-template-columns: repeat(6, minmax(0, 1fr));
  gap: 10px;
}

.funnel-stats div {
  display: grid;
  gap: 2px;
  padding: 12px;
  border-radius: var(--radius);
  background: var(--surface-muted);
}

.funnel-stats strong {
  font-size: 22px;
  line-height: 26px;
}

.funnel-stats span {
  color: var(--text-muted);
  font-size: 11px;
}

.funnel-rates {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
}

.funnel-rates span {
  padding: 6px 10px;
  border-radius: 999px;
  background: var(--brand-soft);
  color: var(--brand);
  font-size: 12px;
}

.metrics-table-wrap {
  border: 1px solid var(--border);
  border-radius: var(--radius);
}

.daily-trend {
  display: grid;
  gap: 7px;
  padding: 12px;
  border-top: 1px solid var(--border);
}

.daily-trend .block-title {
  margin-bottom: 4px;
}

.daily-row {
  display: flex;
  align-items: center;
  gap: 10px;
}

.daily-date {
  flex: 0 0 42px;
  color: var(--text-muted);
  font-size: 11px;
}

.daily-bar {
  flex: 1;
  height: 8px;
  overflow: hidden;
  border-radius: 999px;
  background: var(--surface-muted);
}

.daily-fill {
  height: 100%;
  border-radius: 999px;
  background: var(--brand);
}

.daily-meta {
  flex: 0 0 auto;
  color: var(--text-muted);
  font-size: 11px;
}

.metrics-table th,
.metrics-table td {
  padding: 9px 12px;
}

@media (max-width: 1180px) {
  .funnel-stats {
    grid-template-columns: repeat(3, minmax(0, 1fr));
  }
}

.alias-card h3 {
  margin: 2px 0 0;
  font-size: 17px;
}

.alias-card p {
  margin: 6px 0 0;
}

.alias-row {
  display: flex;
  gap: 10px;
}

.alias-row input,
.alias-row select {
  flex: 1;
  min-width: 0;
  height: 36px;
  padding: 0 10px;
  border: 1px solid var(--border);
  border-radius: var(--radius);
  background: var(--surface);
  color: var(--text);
}

@media (max-width: 1180px) {
  .layout {
    flex-direction: column;
    gap: 16px;
  }

  .list-card,
  .detail-card {
    flex: 0 0 auto;
    width: 100%;
  }

  .detail-card {
    position: static;
  }

  .layout--collapsed {
    gap: 0;
  }

  .layout--collapsed .list-card {
    height: 0;
    min-height: 0;
    padding: 0;
    border: 0;
  }

  .layout--collapsed > .detail-card {
    flex: 0 0 auto;
  }

  .filters {
    flex-wrap: wrap;
  }

  .hero {
    flex-direction: column;
  }
}

.pager {
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 12px;
  margin-top: 0;
  padding: 10px 24px 16px;
  border-top: 1px solid var(--border);
}

.pager :deep(.admin-pagination) {
  margin-top: 0;
}

.merge-search {
  width: 100%;
  margin-bottom: 8px;
  padding: 8px 10px;
  border: 1px solid var(--border);
  border-radius: var(--radius);
  background: var(--panel);
  font-size: 12px;
}
</style>
