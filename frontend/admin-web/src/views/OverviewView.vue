<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { getOverview } from '../api/overview'

/**
 * 运营总览 —— 数据大屏。
 *
 * 数据来自 GET /admin/overview（六个 KPI、告警、按天解析趋势、失败分布）。
 * 版面按「一块画布 + 三条区域」组织：指标带、趋势区、状态栏整行；
 * 面板全部去掉卡片外框，只用发丝线和留白分隔，图表用内联 SVG 绘制。
 */
const TILES = [
  { key: 'active_users', label: '活跃用户', note: '区间内有过更新' },
  { key: 'new_users', label: '新增用户', note: '区间内新注册' },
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

const trend = computed(() => data.value?.parse_trend || [])
const alerts = computed(() => data.value?.alerts || [])
const failures = computed(() => data.value?.error_distribution || [])
const maxFailure = computed(() =>
  Math.max(1, ...failures.value.map((bucket) => Number(bucket.count) || 0))
)
/** 区间内有解析记录时，成功率与 P95 才成立；否则后端给 0，展示成 0% 会误导。 */
const hasParseData = computed(() => trend.value.length > 0)

const totalParses = computed(() =>
  trend.value.reduce((sum, point) => sum + (Number(point.count) || 0), 0)
)
const okParses = computed(() =>
  Math.round(trend.value.reduce((sum, point) => sum + (Number(point.success_rate) || 0) * (Number(point.count) || 0), 0))
)
const failParses = computed(() => Math.max(0, totalParses.value - okParses.value))
const ratePercent = computed(() => {
  const rate = data.value?.kpis?.parse_success_rate
  if (!hasParseData.value || rate === null || rate === undefined) return null
  return Number(rate) * 100
})
const heroRateText = computed(() => (ratePercent.value === null ? '—' : `${ratePercent.value.toFixed(1)}%`))

function fmtTime(value) {
  if (!value) return ''
  const date = new Date(value)
  return Number.isNaN(date.getTime()) ? value : date.toLocaleString('zh-CN', { hour12: false })
}

function shortDate(value) {
  return String(value || '').slice(5)
}

function kpiValue(card) {
  const kpis = data.value?.kpis
  if (!kpis) return '—'
  const raw = kpis[card.key]
  if (raw === null || raw === undefined) return '—'
  if (card.key === 'p95_latency_seconds' && !hasParseData.value) return '—'
  if (card.key === 'model_cost_cny') return `¥${Number(raw).toFixed(2)}`
  if (card.key === 'p95_latency_seconds') return `${Number(raw).toFixed(2)}${card.unit || ''}`
  return `${Number(raw)}${card.unit || ''}`
}

function kpiNote(card) {
  if (card.key === 'p95_latency_seconds' && !hasParseData.value) return '区间内无解析'
  return card.note
}

/**
 * 趋势图几何：逻辑宽 720，分上下两条带 —— 上带画成功率折线（自适应区间），
 * 下带画次数柱。两条带分开，避免两条序列在同一条基线上互相压住。
 */
const chart = computed(() => {
  const W = 720
  const H = 260
  const rateTop = 12
  const rateBottom = 76
  const barTop = 100
  const barBottom = 244
  const points = trend.value

  if (!points.length) {
    return {
      W,
      H,
      barBottom,
      gridLines: [0.33, 0.66].map((ratio) => barTop + (barBottom - barTop) * ratio),
      bars: [],
      rateLine: '',
      areaPath: '',
      hasData: false
    }
  }

  const n = points.length
  const barW = Math.max(7, Math.min(26, (W / n) * 0.42))
  const xOf = (i) => (n === 1 ? W / 2 : ((W - barW) * i) / (n - 1) + barW / 2)

  const maxCount = Math.max(1, ...points.map((point) => Number(point.count) || 0))
  const bars = points.map((point, i) => {
    const h = ((Number(point.count) || 0) / maxCount) * (barBottom - barTop)
    return {
      key: point.date,
      x: xOf(i) - barW / 2,
      y: barBottom - h,
      w: barW,
      h,
      delay: i * 40
    }
  })

  const rates = points.map((point) => Number(point.success_rate) || 0)
  const lo = Math.max(0, Math.min(...rates) - 0.04)
  const hi = 1
  const yRate = (rate) => rateBottom - ((rate - lo) / (hi - lo || 1)) * (rateBottom - rateTop)
  const ratePoints = points.map((point, i) => ({ x: xOf(i), y: yRate(Number(point.success_rate) || 0) }))
  const rateLine = ratePoints.map((point) => `${point.x},${point.y}`).join(' ')
  const areaPath = `M ${ratePoints[0].x},${rateBottom} L ${ratePoints.map((p) => `${p.x},${p.y}`).join(' L ')} L ${ratePoints[ratePoints.length - 1].x},${rateBottom} Z`

  return {
    W,
    H,
    barBottom,
    gridLines: [0.33, 0.66].map((ratio) => barTop + (barBottom - barTop) * ratio),
    bars,
    rateLine,
    areaPath,
    hasData: true
  }
})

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
  <div class="wall">
    <header class="wall-bar">
      <div class="wall-id">
        <span class="live"></span>
        <span class="mono">OPERATIONS WALL</span>
        <span class="wall-sep">/</span>
        <span class="wall-range mono">{{ filters.from }} → {{ filters.to }}</span>
      </div>
      <form class="wall-actions" @submit.prevent="load">
        <input v-model="filters.from" class="ctl" type="date" />
        <input v-model="filters.to" class="ctl" type="date" />
        <button class="ctl ctl--solid" type="submit" :disabled="loading">
          {{ loading ? '统计中' : '查询' }}
        </button>
        <button class="ctl ctl--ghost" type="button" :disabled="loading" @click="resetRange">
          最近 7 天
        </button>
      </form>
    </header>

    <p v-if="error" class="wall-error">{{ error }}</p>

    <section class="metrics">
      <article class="hero">
        <span class="kicker">解析成功率</span>
        <div class="hero-line">
          <strong class="hero-value">{{ heroRateText }}</strong>
          <span class="hero-scope">区间内</span>
        </div>
        <div class="hero-rail">
          <i :style="{ width: `${ratePercent === null ? 0 : Math.min(100, ratePercent)}%` }"></i>
        </div>
        <div class="hero-split">
          <span>成功 <b class="mono">{{ hasParseData ? okParses : '—' }}</b></span>
          <span>失败 <b class="mono">{{ hasParseData ? failParses : '—' }}</b></span>
          <span class="hero-total mono">共 {{ totalParses }} 次</span>
        </div>
      </article>

      <article v-for="card in TILES" :key="card.key" class="metric">
        <span class="kicker">{{ card.label }}</span>
        <strong class="metric-value">{{ kpiValue(card) }}</strong>
        <span class="metric-note">{{ kpiNote(card) }}</span>
      </article>
    </section>

    <section class="stage">
      <div class="plot">
        <header class="plot-head">
          <h2>解析趋势</h2>
          <div class="legend">
            <span class="legend-item"><i class="legend-bar"></i>次数</span>
            <span class="legend-item"><i class="legend-line"></i>成功率</span>
          </div>
        </header>
        <div class="chart-wrap">
          <svg class="chart" :viewBox="`0 0 ${chart.W} ${chart.H}`" preserveAspectRatio="none">
            <defs>
              <linearGradient id="rateFill" x1="0" y1="0" x2="0" y2="1">
                <stop offset="0%" stop-color="#3ddc84" stop-opacity="0.28" />
                <stop offset="100%" stop-color="#3ddc84" stop-opacity="0" />
              </linearGradient>
            </defs>
            <line
              v-for="(y, index) in chart.gridLines"
              :key="`g${index}`"
              class="chart-grid"
              x1="0"
              :y1="y"
              :x2="chart.W"
              :y2="y"
            />
            <line class="chart-base" x1="0" :y1="chart.barBottom" :x2="chart.W" :y2="chart.barBottom" />
            <rect
              v-for="bar in chart.bars"
              :key="bar.key"
              class="chart-bar"
              :x="bar.x"
              :y="bar.y"
              :width="bar.w"
              :height="bar.h"
              rx="2"
              :style="{ animationDelay: `${bar.delay}ms` }"
            />
            <path v-if="chart.hasData" class="chart-area" :d="chart.areaPath" />
            <polyline v-if="chart.hasData" class="chart-rate" :points="chart.rateLine" />
          </svg>
          <p v-if="!chart.hasData" class="chart-empty">区间内没有解析记录</p>
        </div>
        <div class="axis">
          <span v-for="point in trend" :key="point.date" class="mono">{{ shortDate(point.date) }}</span>
        </div>
      </div>

      <aside class="rail">
        <section class="rail-block">
          <header class="rail-head">
            <h3>告警</h3>
            <span class="rail-count mono">{{ alerts.length }}</span>
          </header>
          <ul v-if="alerts.length" class="alerts">
            <li v-for="(alert, index) in alerts" :key="index" class="alert-row" :class="`alert-row--${alert.level}`">
              <span class="alert-dot"></span>
              <div class="alert-body">
                <div class="alert-top">
                  <strong>{{ alert.title }}</strong>
                  <em class="mono">{{ ALERT_TEXT[alert.level] || alert.level }}</em>
                </div>
                <small>{{ alert.detail }}</small>
              </div>
              <router-link v-if="alert.target" class="alert-link" :to="alert.target">处理 →</router-link>
            </li>
          </ul>
          <p v-else class="empty">当前没有告警。</p>
        </section>

        <section class="rail-block rail-block--fail">
          <header class="rail-head">
            <h3>失败分布</h3>
            <span class="rail-count mono">{{ failParses }} 次</span>
          </header>
          <ul v-if="failures.length" class="fails">
            <li v-for="bucket in failures" :key="bucket.label" class="fail">
              <span class="fail-label mono">{{ bucket.label }}</span>
              <span class="fail-track">
                <i :style="{ width: `${Math.max(5, Math.round((Number(bucket.count) / maxFailure) * 100))}%` }"></i>
              </span>
              <span class="fail-count mono">{{ bucket.count }}</span>
            </li>
          </ul>
          <p v-else class="empty">区间内没有解析失败记录。</p>
        </section>
      </aside>
    </section>

    <footer class="wall-foot">
      <span>{{ hasParseData ? `区间内共 ${totalParses} 次解析` : '区间内无解析记录' }}</span>
      <span class="mono">生成于 {{ data ? fmtTime(data.generated_at) : '—' }}</span>
    </footer>
  </div>
</template>

<style scoped>
.wall {
  --hairline: rgba(255, 255, 255, 0.09);
  --ink: #e9eeec;
  --ink-dim: rgba(233, 238, 236, 0.55);
  --ink-faint: rgba(233, 238, 236, 0.34);
  --accent: #3ddc84;

  display: flex;
  flex-direction: column;
  gap: 18px;
  /* 顶栏 64px + 内容区上下内边距 48px，让大屏铺满可视区域 */
  min-height: calc(100vh - 112px);
  padding: 18px 20px 14px;
  border-radius: 14px;
  background:
    radial-gradient(900px 380px at 10% -18%, rgba(61, 220, 132, 0.07), transparent 60%),
    linear-gradient(rgba(255, 255, 255, 0.016) 1px, transparent 1px),
    linear-gradient(90deg, rgba(255, 255, 255, 0.016) 1px, transparent 1px),
    #0a0d0c;
  background-size: auto, 64px 64px, 64px 64px, auto;
  color: var(--ink);
}

.wall-bar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
  flex-wrap: wrap;
}

.wall-id {
  display: flex;
  align-items: center;
  gap: 10px;
  font-size: 11px;
  letter-spacing: 0.14em;
  color: var(--ink-faint);
}

.live {
  width: 6px;
  height: 6px;
  border-radius: 50%;
  background: var(--accent);
  box-shadow: 0 0 0 3px rgba(61, 220, 132, 0.14);
}

.wall-sep {
  opacity: 0.35;
}

.wall-range {
  letter-spacing: 0;
  color: var(--ink-dim);
}

.wall-actions {
  display: flex;
  align-items: center;
  gap: 8px;
}

.ctl {
  height: 30px;
  padding: 0 11px;
  border: 1px solid var(--hairline);
  border-radius: 6px;
  background: transparent;
  color: var(--ink);
  font-size: 12px;
  color-scheme: dark;
}

.ctl:focus {
  outline: none;
  border-color: rgba(61, 220, 132, 0.6);
}

.ctl--solid {
  background: var(--accent);
  border-color: var(--accent);
  color: #06281a;
  font-weight: 600;
}

.ctl--ghost {
  color: var(--ink-dim);
}

.ctl:disabled {
  opacity: 0.45;
  cursor: not-allowed;
}

.wall-error {
  margin: 0;
  padding: 10px 12px;
  border-left: 2px solid #ff5c5c;
  background: rgba(255, 92, 92, 0.09);
  color: #ff9b9b;
  font-size: 13px;
}

/* ---------------- 指标带 ---------------- */

.metrics {
  display: grid;
  grid-template-columns: minmax(230px, 1fr) repeat(5, minmax(0, 0.86fr));
  border-top: 1px solid var(--hairline);
  border-bottom: 1px solid var(--hairline);
}

.hero,
.metric {
  padding: 14px 16px 12px;
  border-left: 1px solid var(--hairline);
}

.hero {
  border-left: 0;
}

.kicker {
  display: block;
  font-size: 10px;
  letter-spacing: 0.14em;
  text-transform: uppercase;
  color: var(--ink-faint);
}

.hero-line {
  display: flex;
  align-items: baseline;
  gap: 8px;
  margin-top: 2px;
}

.hero-value {
  font-size: 40px;
  line-height: 46px;
  font-weight: 600;
  letter-spacing: -0.02em;
  font-variant-numeric: tabular-nums;
}

.hero-scope {
  font-size: 11px;
  color: var(--ink-faint);
}

.hero-rail {
  height: 3px;
  margin: 8px 0 7px;
  border-radius: 999px;
  background: rgba(255, 255, 255, 0.07);
  overflow: hidden;
}

.hero-rail i {
  display: block;
  height: 100%;
  border-radius: 999px;
  background: var(--accent);
  transition: width 0.6s cubic-bezier(0.22, 0.61, 0.36, 1);
}

.hero-split {
  display: flex;
  align-items: baseline;
  gap: 14px;
  font-size: 11px;
  color: var(--ink-faint);
}

.hero-split b {
  color: var(--ink-dim);
  font-weight: 600;
}

.hero-total {
  margin-left: auto;
}

.metric {
  display: flex;
  flex-direction: column;
  justify-content: space-between;
  gap: 6px;
}

.metric-value {
  font-size: 22px;
  line-height: 28px;
  font-weight: 600;
  font-variant-numeric: tabular-nums;
  letter-spacing: -0.01em;
}

.metric-note {
  font-size: 10px;
  color: var(--ink-faint);
}

/* ---------------- 趋势区 ---------------- */

.stage {
  display: grid;
  grid-template-columns: minmax(0, 2.2fr) minmax(300px, 1fr);
  gap: 22px;
  flex: 1;
  min-height: 0;
}

.plot {
  display: flex;
  flex-direction: column;
  min-height: 300px;
}

.plot-head {
  display: flex;
  align-items: baseline;
  justify-content: space-between;
  gap: 12px;
  margin-bottom: 10px;
}

.plot-head h2 {
  margin: 0;
  font-size: 12px;
  font-weight: 600;
  letter-spacing: 0.1em;
  text-transform: uppercase;
  color: var(--ink-dim);
}

.legend {
  display: flex;
  gap: 14px;
  font-size: 11px;
  color: var(--ink-faint);
}

.legend-item {
  display: inline-flex;
  align-items: center;
  gap: 6px;
}

.legend-bar {
  width: 7px;
  height: 7px;
  border-radius: 2px;
  background: rgba(61, 220, 132, 0.45);
}

.legend-line {
  width: 12px;
  height: 2px;
  background: var(--accent);
}

.chart-wrap {
  position: relative;
  flex: 1;
  min-height: 0;
}

.chart {
  width: 100%;
  height: 100%;
  display: block;
}

.chart-grid {
  stroke: rgba(255, 255, 255, 0.055);
  stroke-width: 1;
  vector-effect: non-scaling-stroke;
}

.chart-base {
  stroke: rgba(255, 255, 255, 0.16);
  stroke-width: 1;
  vector-effect: non-scaling-stroke;
}

.chart-bar {
  fill: rgba(61, 220, 132, 0.3);
  transform-box: fill-box;
  transform-origin: bottom;
  animation: bar-in 0.5s cubic-bezier(0.22, 0.61, 0.36, 1) both;
}

@keyframes bar-in {
  from {
    opacity: 0;
    transform: scaleY(0.04);
  }
  to {
    opacity: 1;
    transform: scaleY(1);
  }
}

.chart-area {
  fill: url(#rateFill);
  clip-path: inset(0 100% 0 0);
  animation: reveal-x 0.7s cubic-bezier(0.4, 0, 0.2, 1) 0.45s both;
}

/* 从左往右揭示：clip-path 的百分比按元素包围盒计算，不受描边缩放影响 */
@keyframes reveal-x {
  from {
    clip-path: inset(0 100% 0 0);
  }
  to {
    clip-path: inset(0 0 0 0);
  }
}

.chart-rate {
  fill: none;
  stroke: var(--accent);
  stroke-width: 2;
  stroke-linejoin: round;
  stroke-linecap: round;
  vector-effect: non-scaling-stroke;
  clip-path: inset(0 100% 0 0);
  animation: reveal-x 0.9s cubic-bezier(0.4, 0, 0.2, 1) 0.12s both;
}

.chart-empty {
  position: absolute;
  inset: 0;
  display: grid;
  place-content: center;
  margin: 0;
  color: var(--ink-faint);
  font-size: 13px;
}

.axis {
  display: flex;
  justify-content: space-between;
  margin-top: 8px;
  padding-bottom: 2px;
  font-size: 10px;
  color: var(--ink-faint);
}

/* ---------------- 右侧状态栏 ---------------- */

.rail {
  display: flex;
  flex-direction: column;
  gap: 18px;
  padding-left: 20px;
  border-left: 1px solid var(--hairline);
  min-height: 0;
}

.rail-block {
  display: flex;
  flex-direction: column;
  min-height: 0;
}

.rail-block--fail {
  flex: 1;
}

.rail-head {
  display: flex;
  align-items: baseline;
  justify-content: space-between;
  gap: 10px;
  padding-bottom: 8px;
  border-bottom: 1px solid var(--hairline);
}

.rail-head h3 {
  margin: 0;
  font-size: 12px;
  font-weight: 600;
  letter-spacing: 0.1em;
  text-transform: uppercase;
  color: var(--ink-dim);
}

.rail-count {
  font-size: 11px;
  color: var(--ink-faint);
}

.alerts {
  display: grid;
  margin: 0;
  padding: 0;
  list-style: none;
  overflow: auto;
}

.alert-row {
  display: flex;
  align-items: flex-start;
  gap: 10px;
  padding: 11px 0;
  border-bottom: 1px solid rgba(255, 255, 255, 0.05);
}

.alert-row:last-child {
  border-bottom: 0;
}

.alert-dot {
  flex: 0 0 auto;
  width: 5px;
  height: 5px;
  margin-top: 7px;
  border-radius: 50%;
  background: var(--ink-faint);
}

.alert-row--warn .alert-dot {
  background: #f5b544;
}
.alert-row--bad .alert-dot {
  background: #ff5c5c;
}
.alert-row--info .alert-dot {
  background: var(--accent);
}

.alert-body {
  display: grid;
  gap: 2px;
  min-width: 0;
}

.alert-top {
  display: flex;
  align-items: baseline;
  gap: 8px;
}

.alert-top strong {
  font-size: 13px;
  font-weight: 600;
}

.alert-top em {
  font-style: normal;
  font-size: 10px;
  letter-spacing: 0.08em;
  color: var(--ink-faint);
}

.alert-body small {
  font-size: 12px;
  line-height: 17px;
  color: var(--ink-dim);
}

.alert-link {
  margin-left: auto;
  flex: 0 0 auto;
  font-size: 12px;
  color: var(--accent);
  white-space: nowrap;
}

.fails {
  display: flex;
  flex-direction: column;
  gap: 12px;
  margin: 14px 0 0;
  padding: 0;
  list-style: none;
}

.fail {
  display: grid;
  grid-template-columns: 96px minmax(0, 1fr) 26px;
  align-items: center;
  gap: 10px;
}

.fail-label {
  font-size: 11px;
  color: var(--ink-dim);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.fail-track {
  height: 4px;
  border-radius: 999px;
  background: rgba(255, 255, 255, 0.06);
  overflow: hidden;
}

.fail-track i {
  display: block;
  height: 100%;
  border-radius: 999px;
  background: #ff8f6b;
  transform-origin: left;
  animation: bar-in-x 0.5s ease both;
}

@keyframes bar-in-x {
  from {
    transform: scaleX(0.02);
  }
  to {
    transform: scaleX(1);
  }
}

.fail-count {
  font-size: 11px;
  text-align: right;
  color: var(--ink-dim);
}

.empty {
  margin: 0;
  padding: 16px 0;
  color: var(--ink-faint);
  font-size: 12px;
}

.wall-foot {
  display: flex;
  justify-content: space-between;
  padding-top: 10px;
  border-top: 1px solid var(--hairline);
  font-size: 11px;
  color: var(--ink-faint);
}

.mono {
  font-family: ui-monospace, "SF Mono", Menlo, Consolas, monospace;
}

@media (max-width: 1180px) {
  .metrics {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }

  /* 两列时只在右列留分隔线（nth-child 偶数落在左列），避免容器左边缘多出一条线 */
  .metric:nth-child(even) {
    border-left: 0;
  }

  .hero {
    grid-column: 1 / -1;
    border-bottom: 1px solid var(--hairline);
  }

  .stage {
    grid-template-columns: minmax(0, 1fr);
  }

  .rail {
    padding-left: 0;
    padding-top: 18px;
    border-left: 0;
    border-top: 1px solid var(--hairline);
  }
}

@media (prefers-reduced-motion: reduce) {
  .chart-bar,
  .chart-area,
  .chart-rate,
  .fail-track i {
    animation: none;
  }

  .chart-area,
  .chart-rate {
    clip-path: none;
  }

  .hero-rail i {
    transition: none;
  }
}
</style>
