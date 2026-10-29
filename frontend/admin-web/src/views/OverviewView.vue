<script setup>
import { onMounted, reactive, ref } from 'vue'
import { getOverview } from '../api/overview'

/**
 * 运营总览。
 *
 * 数据全部来自后端聚合接口：六个 KPI、实时告警、按天解析趋势与失败分布。
 * 告警是实时算出来的运营提示（不落库），点 target 可跳到对应模块。
 * 日期按 UTC 解释（与后端一致），默认最近 7 天。
 */
const KPI_CARDS = [
  { key: 'active_users', label: '活跃用户', note: '区间内有过更新' },
  { key: 'new_users', label: '新增用户', note: '区间内新注册' },
  { key: 'parse_success_rate', label: '解析成功率', percent: true, note: '来自解析日志' },
  { key: 'p95_latency_seconds', label: 'P95 延迟', unit: 's', note: '解析耗时' },
  { key: 'model_cost_cny', label: '模型成本', unit: '元', note: '区间内合计' },
  { key: 'pending_requests', label: '待处理工单', note: '导出 + 删除' }
]
const ALERT_TEXT = { info: '提示', warn: '注意', bad: '严重' }

function isoDate(date) {
  const pad = (value) => String(value).padStart(2, '0')
  return `${date.getUTCFullYear()}-${pad(date.getUTCMonth() + 1)}-${pad(date.getUTCDate())}`
}

const today = new Date()
const defaultTo = isoDate(today)
const defaultFrom = isoDate(new Date(today.getTime() - 6 * 24 * 3600 * 1000))

const filters = reactive({ from: defaultFrom, to: defaultTo })
const data = ref(null)
const loading = ref(false)
const error = ref('')

function fmtTime(value) {
  if (!value) return ''
  const date = new Date(value)
  return Number.isNaN(date.getTime()) ? value : date.toLocaleString('zh-CN', { hour12: false })
}

function kpiValue(card) {
  const kpis = data.value?.kpis
  if (!kpis) return '—'
  const raw = kpis[card.key]
  if (raw === null || raw === undefined) return '—'
  if (card.percent) return `${(Number(raw) * 100).toFixed(1)}%`
  if (card.key === 'model_cost_cny') return `¥${Number(raw).toFixed(2)}`
  if (card.key === 'p95_latency_seconds') return `${Number(raw).toFixed(2)}${card.unit || ''}`
  return `${Number(raw)}${card.unit || ''}`
}

function trendWidth(rate) {
  return `${Math.max(2, Math.round(Number(rate || 0) * 100))}%`
}

async function load() {
  loading.value = true
  error.value = ''
  try {
    data.value = await getOverview({ ...filters })
  } catch (err) {
    error.value = err.message
  } finally {
    loading.value = false
  }
}

function resetRange() {
  filters.from = defaultFrom
  filters.to = defaultTo
  load()
}

onMounted(load)
</script>

<template>
  <div class="overview">
    <section class="card">
      <form class="filters" @submit.prevent="load">
        <input v-model="filters.from" class="input" type="date" />
        <span class="dash">—</span>
        <input v-model="filters.to" class="input" type="date" />
        <button class="btn btn--primary" type="submit" :disabled="loading">查询</button>
        <button class="btn" type="button" :disabled="loading" @click="resetRange">最近 7 天</button>
        <span v-if="data" class="generated">生成于 {{ fmtTime(data.generated_at) }}</span>
      </form>
      <div v-if="error" class="alert">{{ error }}</div>
      <p v-if="loading" class="hint">统计中…</p>
    </section>

    <section class="kpis">
      <article v-for="card in KPI_CARDS" :key="card.key" class="card kpi">
        <span class="kpi-label">{{ card.label }}</span>
        <strong class="kpi-value">{{ kpiValue(card) }}</strong>
        <small class="hint">{{ card.note }}</small>
      </article>
    </section>

    <section class="card">
      <h2>告警</h2>
      <ul class="alerts">
        <li v-for="(alert, index) in data?.alerts || []" :key="index" class="alert-item" :class="`alert-item--${alert.level}`">
          <span class="alert-level">{{ ALERT_TEXT[alert.level] || alert.level }}</span>
          <div>
            <strong>{{ alert.title }}</strong>
            <small>{{ alert.detail }}</small>
          </div>
          <router-link v-if="alert.target" class="alert-link" :to="alert.target">去处理</router-link>
        </li>
      </ul>
    </section>

    <section class="card">
      <h2>解析趋势</h2>
      <p class="hint">按天统计解析次数与成功率；失败次数 = 总数 × (1 - 成功率)。</p>
      <table v-if="(data?.parse_trend || []).length" class="trend">
        <thead>
          <tr>
            <th>日期</th>
            <th>次数</th>
            <th>成功率</th>
          </tr>
        </thead>
        <tbody>
          <tr v-for="point in data.parse_trend" :key="point.date">
            <td class="mono">{{ point.date }}</td>
            <td>{{ point.count }}</td>
            <td>
              <div class="bar-row">
                <div class="bar">
                  <span class="bar-fill" :style="{ width: trendWidth(point.success_rate) }"></span>
                </div>
                <span class="mono">{{ (Number(point.success_rate) * 100).toFixed(1) }}%</span>
              </div>
            </td>
          </tr>
        </tbody>
      </table>
      <p v-else class="hint">所选区间内没有解析记录。</p>
    </section>

    <section class="card">
      <h2>失败分布</h2>
      <div v-if="(data?.error_distribution || []).length" class="chips">
        <span v-for="bucket in data.error_distribution" :key="bucket.label" class="chip">
          <span class="mono">{{ bucket.label }}</span>
          <strong>{{ bucket.count }}</strong>
        </span>
      </div>
      <p v-else class="hint">所选区间内没有失败记录。</p>
    </section>
  </div>
</template>

<style scoped>
.overview {
  display: grid;
  gap: 16px;
  max-width: 1080px;
}

.filters {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 8px;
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

.dash {
  color: var(--text-muted);
}

.generated {
  margin-left: auto;
  color: var(--text-muted);
  font-size: 12px;
}

.kpis {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: 16px;
}

.kpi {
  display: grid;
  gap: 4px;
  padding: 16px;
}

.kpi-label {
  color: var(--text-muted);
  font-size: 13px;
}

.kpi-value {
  font-size: 24px;
  line-height: 30px;
}

h2 {
  margin: 0 0 6px;
  font-size: 15px;
}

.hint {
  margin: 0;
  color: var(--text-muted);
  font-size: 13px;
  line-height: 20px;
}

.alerts {
  display: grid;
  gap: 8px;
  margin: 12px 0 0;
  padding: 0;
  list-style: none;
}

.alert-item {
  display: flex;
  align-items: center;
  gap: 12px;
  padding: 10px 12px;
  border-radius: var(--radius);
  background: var(--surface-muted);
}

.alert-item div {
  display: grid;
  line-height: 18px;
}

.alert-item small {
  color: var(--text-muted);
  font-size: 12px;
}

.alert-level {
  flex: 0 0 auto;
  padding: 2px 8px;
  border-radius: 999px;
  font-size: 12px;
}

.alert-item--info .alert-level {
  background: var(--surface);
  color: var(--text-muted);
}

.alert-item--warn {
  background: #fff8ec;
}

.alert-item--warn .alert-level {
  background: #ffe9c2;
  color: #9a6400;
}

.alert-item--bad {
  background: #fdecea;
}

.alert-item--bad .alert-level {
  background: #f9d4d0;
  color: var(--danger);
}

.alert-link {
  margin-left: auto;
  color: var(--brand);
  font-size: 13px;
}

.trend {
  width: 100%;
  border-collapse: collapse;
  margin-top: 12px;
}

.trend th,
.trend td {
  padding: 8px;
  border-bottom: 1px solid var(--border);
  text-align: left;
  font-size: 13px;
}

.trend th {
  color: var(--text-muted);
  font-weight: 500;
}

.bar-row {
  display: flex;
  align-items: center;
  gap: 10px;
}

.bar {
  flex: 1;
  height: 8px;
  border-radius: 999px;
  background: var(--surface-muted);
  overflow: hidden;
}

.bar-fill {
  display: block;
  height: 100%;
  background: var(--brand);
}

.mono {
  font-family: ui-monospace, "SF Mono", Menlo, Consolas, monospace;
}

.chips {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  margin-top: 12px;
}

.chip {
  display: inline-flex;
  align-items: center;
  gap: 8px;
  padding: 6px 10px;
  border-radius: 999px;
  background: var(--surface-muted);
  font-size: 12px;
}
</style>