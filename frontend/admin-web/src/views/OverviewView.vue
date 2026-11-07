<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { Coin, Tickets, Timer, TrendCharts, User, UserFilled } from '@element-plus/icons-vue'
import { getOverview } from '../api/overview'

/**
 * 运营总览 —— 数据大屏。
 *
 * 版面只保留能形成判断的内容：核心指标、解析趋势、失败原因。
 * 后端按天返回的解析趋势在缺失日期上补 0，成功率只在有解析的日期连线，
 * 避免像旧版一样把 11-02 和 11-06 挤在一起。
 */
const DAY_MS = 86400000
const RANGE_PRESETS = [7, 30, 90]
const ALERT_TEXT = { info: '提示', warn: '注意', bad: '严重' }
const ERROR_LABELS = {
  RATE_LIMIT: '请求限流',
  TIMEOUT: '解析超时',
  TIMEOUT_ERROR: '解析超时',
  PARSE_ERROR: '解析失败',
  MODEL_ERROR: '模型异常',
  NETWORK: '网络异常',
  UNKNOWN: '未知错误'
}

const TILES = [
  { key: 'active_users', label: '活跃用户', note: '区间内有过更新', icon: User },
  { key: 'new_users', label: '新增用户', note: '区间内新注册', icon: UserFilled },
  { key: 'p95_latency_seconds', label: 'P95 延迟', note: '解析耗时分位', icon: Timer },
  { key: 'model_cost_cny', label: '模型成本', note: '区间内合计', icon: Coin },
  { key: 'pending_requests', label: '待处理工单', note: '导出 + 删除', icon: Tickets }
]

const RING_RADIUS = 52
const RING_LENGTH = 2 * Math.PI * RING_RADIUS

function isoDate(date) {
  const pad = (value) => String(value).padStart(2, '0')
  return `${date.getUTCFullYear()}-${pad(date.getUTCMonth() + 1)}-${pad(date.getUTCDate())}`
}

function parseIso(value) {
  const match = /^(\d{4})-(\d{2})-(\d{2})$/.exec(value || '')
  if (!match) return null
  const date = new Date(Date.UTC(Number(match[1]), Number(match[2]) - 1, Number(match[3])))
  return Number.isNaN(date.getTime()) ? null : date
}

function fmtClock(value) {
  if (!value) return '—'
  const date = new Date(value)
  return Number.isNaN(date.getTime()) ? '—' : date.toLocaleTimeString('zh-CN', { hour12: false })
}

function niceMax(value) {
  if (value <= 4) return 4
  const power = 10 ** Math.floor(Math.log10(value))
  const ratio = value / power
  const nice = ratio <= 1 ? 1 : ratio <= 2 ? 2 : ratio <= 5 ? 5 : 10
  return nice * power
}

const today = new Date()
const defaultTo = isoDate(today)
const defaultFrom = isoDate(new Date(today.getTime() - 6 * DAY_MS))

const filters = reactive({ from: defaultFrom, to: defaultTo })
const applied = reactive({ from: defaultFrom, to: defaultTo })
const activePreset = ref(7)
const data = ref(null)
const loading = ref(false)
const error = ref('')
const hovered = ref(null)

const kpis = computed(() => data.value?.kpis || {})
const trend = computed(() => data.value?.parse_trend || [])
const failures = computed(() => data.value?.error_distribution || [])
const alerts = computed(() => data.value?.alerts || [])
const meaningfulAlerts = computed(() =>
  alerts.value.filter((alert) => !(alert.level === 'info' && alert.title === '运行正常'))
)
const hasParseData = computed(() => trend.value.length > 0)

/** 把后端稀疏的按天数据补齐成连续日期，图表才能保持真实时间间隔。 */
const daySeries = computed(() => {
  const from = parseIso(applied.from)
  const to = parseIso(applied.to)
  if (!from || !to || from > to) return []
  const days = Math.min(90, Math.round((to - from) / DAY_MS) + 1)
  const byDate = new Map(trend.value.map((point) => [point.date, point]))
  return Array.from({ length: days }, (_, index) => {
    const date = new Date(from.getTime() + index * DAY_MS)
    const key = isoDate(date)
    const point = byDate.get(key)
    return {
      date: key,
      label: key.slice(5),
      count: point ? Number(point.count) || 0 : 0,
      rate: point ? Number(point.success_rate) : null,
      hasData: Boolean(point)
    }
  })
})

const totalParses = computed(() => daySeries.value.reduce((sum, point) => sum + point.count, 0))
const okParses = computed(() =>
  Math.round(
    trend.value.reduce(
      (sum, point) => sum + (Number(point.success_rate) || 0) * (Number(point.count) || 0),
      0
    )
  )
)
const failParses = computed(() => Math.max(0, totalParses.value - okParses.value))
const failRateValue = computed(() =>
  totalParses.value > 0 ? (failParses.value / totalParses.value) * 100 : null
)
const failRateText = computed(() =>
  failRateValue.value === null ? '—' : `${failRateValue.value.toFixed(1)}%`
)
const activeDayCount = computed(() => daySeries.value.filter((point) => point.hasData).length)
const failureTrend = computed(() =>
  daySeries.value.map((point) => ({
    date: point.date,
    label: point.label,
    fail: point.rate === null ? 0 : Math.max(0, Math.round(point.count * (1 - point.rate)))
  }))
)
const failureMax = computed(() => Math.max(1, ...failureTrend.value.map((item) => item.fail)))
const successPercent = computed(() =>
  totalParses.value > 0 ? (okParses.value / totalParses.value) * 100 : 0
)
const avgDailyParses = computed(() =>
  daySeries.value.length > 0 ? (totalParses.value / daySeries.value.length).toFixed(1) : '—'
)
const p95Text = computed(() => {
  const value = kpis.value.p95_latency_seconds
  if (!hasParseData.value || value === null || value === undefined) return '—'
  return `${Number(value).toFixed(2)}s`
})
const ratePercent = computed(() => {
  const rate = kpis.value.parse_success_rate
  if (!hasParseData.value || rate === null || rate === undefined) return null
  return Number(rate) * 100
})
const rateText = computed(() => (ratePercent.value === null ? '—' : `${ratePercent.value.toFixed(1)}%`))
const ringDash = computed(() => {
  const percent = ratePercent.value === null ? 0 : Math.min(100, Math.max(0, ratePercent.value))
  return `${(RING_LENGTH * percent) / 100} ${RING_LENGTH}`
})

const status = computed(() => {
  if (loading.value) return { text: '统计中', tone: 'muted' }
  if (!data.value) return { text: '待统计', tone: 'muted' }
  if (meaningfulAlerts.value.length) {
    const bad = meaningfulAlerts.value.some((alert) => alert.level === 'bad')
    return { text: `${meaningfulAlerts.value.length} 项异常`, tone: bad ? 'bad' : 'warn' }
  }
  return { text: '运行正常', tone: 'ok' }
})
const generatedText = computed(() => (data.value?.generated_at ? fmtClock(data.value.generated_at) : '—'))

function kpiValue(card) {
  const raw = kpis.value[card.key]
  if (raw === null || raw === undefined) return '—'
  if (card.key === 'p95_latency_seconds' && !hasParseData.value) return '—'
  if (card.key === 'model_cost_cny') return `¥${Number(raw).toFixed(2)}`
  if (card.key === 'p95_latency_seconds') return `${Number(raw).toFixed(2)}s`
  return Number(raw).toLocaleString('zh-CN')
}

function kpiNote(card) {
  if (card.key === 'p95_latency_seconds' && !hasParseData.value) return '区间内无解析'
  if (card.key === 'pending_requests' && Number(kpis.value.pending_requests || 0) === 0) return '当前无积压'
  return card.note
}

function failureLabel(label) {
  return ERROR_LABELS[label] || label || '未知错误'
}

function failurePercent(count) {
  if (failParses.value <= 0) return 0
  return Math.max(4, Math.round((Number(count) / failParses.value) * 100))
}

/** 图表几何：柱状图看解析量，折线看成功率；缺失日期不连线。 */
const chart = computed(() => {
  const W = 960
  const H = 340
  const pad = { top: 24, right: 52, bottom: 34, left: 48 }
  const plotW = W - pad.left - pad.right
  const plotH = H - pad.top - pad.bottom
  const series = daySeries.value
  const n = series.length
  if (!n) {
    return { W, H, pad, plotW, plotH, bars: [], grid: [], lines: [], bridges: [], xTicks: [], hasData: false, hasGap: false }
  }

  const maxCount = Math.max(0, ...series.map((point) => point.count))
  const yMax = niceMax(maxCount)
  const xOf = (index) => (n === 1 ? pad.left + plotW / 2 : pad.left + (plotW * index) / (n - 1))
  const yCount = (value) => pad.top + plotH - (value / yMax) * plotH
  const yRate = (value) => pad.top + plotH - value * plotH
  const slot = n === 1 ? plotW : plotW / n
  const barW = Math.max(3, Math.min(26, slot * 0.42))

  const bars = series.map((point, index) => {
    const cx = xOf(index)
    const top = yCount(point.count)
    const rateY = point.rate === null || !point.hasData ? null : yRate(point.rate)
    return {
      ...point,
      x: cx - barW / 2,
      y: top,
      w: barW,
      h: Math.max(0, pad.top + plotH - top),
      cx,
      rateY,
      ratePct: rateY === null ? null : (rateY / H) * 100,
      hitX: cx - slot / 2,
      hitW: slot,
      xPct: (cx / W) * 100,
      tipY: (Math.max(72, Math.min(top, rateY ?? top)) / H) * 100,
      delay: Math.min(index * 12, 280)
    }
  })

  const grid = [0, 0.25, 0.5, 0.75, 1].map((ratio) => ({
    y: pad.top + plotH * ratio,
    count: Math.round(yMax * (1 - ratio)),
    rate: `${Math.round((1 - ratio) * 100)}%`
  }))

  const segments = []
  let current = []
  series.forEach((point, index) => {
    if (point.rate === null || !point.hasData) {
      if (current.length) {
        segments.push(current)
        current = []
      }
    } else {
      current.push({ x: xOf(index), y: yRate(point.rate) })
    }
  })
  if (current.length) segments.push(current)

  const lines = segments
    .filter((segment) => segment.length > 1)
    .map((segment) => segment.map((point) => `${point.x},${point.y}`).join(' '))

  // 真正有解析的日期点；相邻两个点之间如果隔着空白天，用虚线桥接，
  // 既保持折线连续，也不把无数据日期伪装成真实采样。
  const dataPoints = series
    .map((point, index) =>
      point.hasData && point.rate !== null
        ? { index, x: xOf(index), y: yRate(point.rate) }
        : null
    )
    .filter(Boolean)
  const bridges = []
  for (let index = 1; index < dataPoints.length; index += 1) {
    const previous = dataPoints[index - 1]
    const current = dataPoints[index]
    if (current.index - previous.index > 1) {
      bridges.push(`${previous.x},${previous.y} ${current.x},${current.y}`)
    }
  }

  const tickStep = n <= 12 ? 1 : Math.ceil(n / 7)
  const xTicks = series
    .map((point, index) => ({ ...point, xPct: (xOf(index) / W) * 100 }))
    .filter((_, index) => index % tickStep === 0 || index === n - 1)

  return {
    W,
    H,
    pad,
    plotW,
    plotH,
    bars,
    grid,
    lines,
    bridges,
    xTicks,
    hasData: trend.value.length > 0,
    hasGap: bridges.length > 0
  }
})

function setPreset(days) {
  const to = new Date()
  const from = new Date(to.getTime() - (days - 1) * DAY_MS)
  filters.from = isoDate(from)
  filters.to = isoDate(to)
  activePreset.value = days
  load()
}

function applyCustom() {
  activePreset.value = 0
  load()
}

async function load() {
  const from = parseIso(filters.from)
  const to = parseIso(filters.to)
  if (!from || !to) {
    error.value = '请选择有效的日期范围'
    return
  }
  if (from > to) {
    error.value = '开始日期不能晚于结束日期'
    return
  }
  const days = Math.round((to - from) / DAY_MS) + 1
  if (days > 90) {
    error.value = '单次最多查询 90 天'
    return
  }

  loading.value = true
  error.value = ''
  hovered.value = null
  try {
    data.value = await getOverview({ from: filters.from, to: filters.to })
    applied.from = filters.from
    applied.to = filters.to
  } catch (err) {
    error.value = err.message
  } finally {
    loading.value = false
  }
}

onMounted(load)
</script>

<template>
  <div class="wall">
    <header class="wall-bar">
      <div class="wall-id">
        <span class="live" :class="`live--${status.tone}`"></span>
        <span class="eyebrow mono">OPERATIONS / OVERVIEW</span>
        <span class="status-pill" :class="`status-pill--${status.tone}`">
          <i></i>{{ status.text }}
        </span>
      </div>

      <div class="wall-actions">
        <span class="updated mono">更新于 {{ generatedText }}</span>
        <div class="range-group" role="group" aria-label="快捷时间范围">
          <button
            v-for="days in RANGE_PRESETS"
            :key="days"
            class="range-chip"
            :class="{ 'range-chip--active': activePreset === days }"
            type="button"
            :disabled="loading"
            @click="setPreset(days)"
          >
            {{ days }}天
          </button>
        </div>
        <div class="date-range">
          <input v-model="filters.from" class="date-input mono" type="date" aria-label="开始日期" />
          <span class="range-arrow">→</span>
          <input v-model="filters.to" class="date-input mono" type="date" aria-label="结束日期" />
        </div>
        <button class="apply-btn" type="button" :disabled="loading" @click="applyCustom">
          {{ loading ? '统计中' : '应用' }}
        </button>
      </div>
    </header>

    <p v-if="error" class="wall-error">{{ error }}</p>

    <section v-if="meaningfulAlerts.length" class="alert-strip">
      <article
        v-for="(alert, index) in meaningfulAlerts"
        :key="index"
        class="alert-item"
        :class="`alert-item--${alert.level}`"
      >
        <span class="alert-level">{{ ALERT_TEXT[alert.level] || alert.level }}</span>
        <div class="alert-copy">
          <strong>{{ alert.title }}</strong>
          <small>{{ alert.detail }}</small>
        </div>
        <router-link v-if="alert.target" class="alert-link" :to="alert.target">处理 →</router-link>
      </article>
    </section>

    <section class="metrics">
      <article class="hero-card">
        <div class="hero-ring">
          <svg viewBox="0 0 132 132" aria-hidden="true">
            <circle class="ring-track" cx="66" cy="66" :r="RING_RADIUS" />
            <circle class="ring-value" cx="66" cy="66" :r="RING_RADIUS" :stroke-dasharray="ringDash" />
          </svg>
          <div class="ring-center">
            <strong>{{ rateText }}</strong>
            <span>成功率</span>
          </div>
        </div>
        <div class="hero-copy">
          <span class="kicker"><el-icon><TrendCharts /></el-icon> 解析成功率</span>
          <div class="hero-stats">
            <div><b class="mono">{{ hasParseData ? okParses : '—' }}</b><small>成功</small></div>
            <div><b class="mono">{{ hasParseData ? failParses : '—' }}</b><small>失败</small></div>
            <div><b class="mono">{{ hasParseData ? totalParses : '—' }}</b><small>总计</small></div>
          </div>
          <span class="hero-note">
            {{ hasParseData ? `区间内共 ${totalParses} 次解析` : '区间内无解析记录' }}
          </span>
        </div>
      </article>

      <article v-for="card in TILES" :key="card.key" class="metric-card">
        <div class="metric-top">
          <span class="kicker">{{ card.label }}</span>
          <el-icon class="metric-icon"><component :is="card.icon" /></el-icon>
        </div>
        <strong class="metric-value">{{ kpiValue(card) }}</strong>
        <span class="metric-note">{{ kpiNote(card) }}</span>
      </article>
    </section>

    <section class="dashboard">
      <article class="panel chart-panel">
        <header class="panel-head">
          <div>
            <span class="kicker">PARSE VOLUME / SUCCESS RATE</span>
            <h2>解析趋势</h2>
          </div>
          <div class="legend">
            <span><i class="legend-bar"></i>解析量</span>
            <span><i class="legend-line"></i>成功率</span>
            <span v-if="chart.hasGap"><i class="legend-dash"></i>无数据日期</span>
          </div>
        </header>

        <div class="chart-shell" @mouseleave="hovered = null">
          <svg class="chart" :viewBox="`0 0 ${chart.W} ${chart.H}`" preserveAspectRatio="none" role="img" aria-label="解析趋势图">
            <defs>
              <linearGradient id="barFill" x1="0" y1="0" x2="0" y2="1">
                <stop offset="0%" stop-color="#0f9d58" stop-opacity="0.88" />
                <stop offset="100%" stop-color="#0f9d58" stop-opacity="0.42" />
              </linearGradient>
              <filter id="lineGlow" x="-20%" y="-20%" width="140%" height="140%">
                <feGaussianBlur stdDeviation="3" result="blur" />
                <feMerge>
                  <feMergeNode in="blur" />
                  <feMergeNode in="SourceGraphic" />
                </feMerge>
              </filter>
            </defs>

            <g class="chart-grid">
              <line
                v-for="(line, index) in chart.grid"
                :key="`grid-${index}`"
                :x1="chart.pad.left"
                :y1="line.y"
                :x2="chart.W - chart.pad.right"
                :y2="line.y"
              />
            </g>

            <g class="chart-bars">
              <rect
                v-for="bar in chart.bars"
                :key="`bar-${bar.date}`"
                :x="bar.x"
                :y="bar.y"
                :width="bar.w"
                :height="bar.h"
                rx="3"
                :style="{ animationDelay: `${bar.delay}ms` }"
              />
            </g>

            <g class="chart-lines">
              <polyline
                v-for="(bridge, index) in chart.bridges"
                :key="`bridge-${index}-${data?.generated_at || ''}`"
                class="chart-bridge"
                :points="bridge"
              />
              <polyline
                v-for="(line, index) in chart.lines"
                :key="`line-${index}-${data?.generated_at || ''}`"
                :points="line"
                pathLength="1"
                :style="{ animationDelay: `${index * 120}ms` }"
              />
            </g>

            <g class="chart-hits">
              <rect
                v-for="bar in chart.bars"
                :key="`hit-${bar.date}`"
                :x="bar.hitX"
                :y="chart.pad.top"
                :width="bar.hitW"
                :height="chart.plotH"
                @mouseenter="hovered = bar"
              />
            </g>
          </svg>

          <div class="y-axis y-axis--left">
            <span v-for="(line, index) in chart.grid" :key="`yl-${index}`" :style="{ top: `${(line.y / chart.H) * 100}%` }">
              {{ line.count }}
            </span>
          </div>
          <div class="y-axis y-axis--right">
            <span v-for="(line, index) in chart.grid" :key="`yr-${index}`" :style="{ top: `${(line.y / chart.H) * 100}%` }">
              {{ line.rate }}
            </span>
          </div>
          <div class="x-axis">
            <span v-for="tick in chart.xTicks" :key="tick.date" :style="{ left: `${tick.xPct}%` }">
              {{ tick.label }}
            </span>
          </div>

          <span
            v-for="point in chart.bars.filter((bar) => bar.ratePct !== null)"
            :key="`point-${point.date}`"
            class="chart-point"
            :style="{ left: `${point.xPct}%`, top: `${point.ratePct}%`, animationDelay: `${420 + point.delay}ms` }"
            @mouseenter="hovered = point"
          ></span>

          <div
            v-if="hovered"
            class="chart-tip"
            :style="{ left: `${hovered.xPct}%`, top: `${hovered.tipY}%` }"
          >
            <strong>{{ hovered.date }}</strong>
            <span>{{ hovered.count }} 次解析</span>
            <span v-if="hovered.rate !== null">成功率 {{ (hovered.rate * 100).toFixed(1) }}%</span>
            <span v-else>当日无解析</span>
          </div>

          <p v-if="!chart.hasData" class="chart-empty">区间内没有解析记录</p>
        </div>
      </article>

      <aside class="panel fail-panel">
        <header class="panel-head">
          <div>
            <span class="kicker">ERROR MIX</span>
            <h2>失败原因</h2>
          </div>
          <span class="panel-count mono">{{ failParses }} 次</span>
        </header>

        <div class="fail-summary">
          <div><strong>{{ failRateText }}</strong><span>失败率</span></div>
          <div><strong>{{ failParses }}</strong><span>失败次数</span></div>
          <div><strong>{{ failures.length }}</strong><span>错误类型</span></div>
        </div>

        <div v-if="hasParseData" class="quality-split">
          <span class="quality-track">
            <i class="quality-ok" :style="{ width: `${successPercent}%` }"></i>
            <i class="quality-bad" :style="{ width: `${100 - successPercent}%` }"></i>
          </span>
          <div class="quality-labels">
            <span>成功 {{ okParses }}</span>
            <span>失败 {{ failParses }}</span>
          </div>
        </div>

        <ul v-if="failures.length" class="fail-list">
          <li v-for="bucket in failures" :key="bucket.label" class="fail-row">
            <div class="fail-top">
              <span>{{ failureLabel(bucket.label) }}</span>
              <b class="mono">{{ bucket.count }}</b>
            </div>
            <span class="fail-track">
              <i :style="{ width: `${failurePercent(bucket.count)}%` }"></i>
            </span>
          </li>
        </ul>

        <div v-else class="fail-empty">
          <span class="ok-mark">✓</span>
          <strong>没有失败记录</strong>
          <small>{{ hasParseData ? '当前区间内解析全部成功' : '当前区间内没有解析记录' }}</small>
        </div>

        <div class="fail-trend">
          <div class="fail-trend-head">
            <span>每日失败</span>
            <span class="mono">{{ failParses }} 次</span>
          </div>
          <div class="fail-trend-bars">
            <span
              v-for="item in failureTrend"
              :key="`fail-${item.date}`"
              class="fail-day"
              :title="`${item.date} · ${item.fail} 次失败`"
            >
              <i
                :class="{ 'is-zero': item.fail === 0 }"
                :style="{ height: item.fail === 0 ? '2px' : `${Math.max(4, (item.fail / failureMax) * 100)}%` }"
              ></i>
            </span>
          </div>
        </div>

        <div class="fail-observations">
          <span class="kicker">OBSERVATIONS</span>
          <ul>
            <li>日均解析 {{ avgDailyParses }} 次，P95 延迟 {{ p95Text }}。</li>
            <li v-if="failures.length">
              主要错误为「{{ failureLabel(failures[0].label) }}」，建议检查对应调用配置。
            </li>
            <li v-else>当前区间没有失败记录。</li>
            <li v-if="failRateValue !== null && failRateValue < 10">失败率低于 10% 警戒线，整体质量稳定。</li>
            <li v-else-if="failRateValue !== null">失败率高于 10% 警戒线，建议优先排查。</li>
            <li>区间内 {{ activeDayCount }} 天有解析，{{ daySeries.length }} 天无记录。</li>
          </ul>
        </div>

        <p class="fail-note">失败率 = 失败次数 / 区间解析总数；失败原因按次数排序，超出面板高度可滚动查看。</p>
      </aside>
    </section>
  </div>
</template>

<style scoped>
.wall {
  --hairline: #e3e8e5;
  --ink: #16181d;
  --ink-dim: #5f6874;
  --ink-faint: #8b94a1;
  --accent: #0f9d58;

  display: flex;
  flex-direction: column;
  gap: 12px;
  width: 100%;
  max-width: none;
  min-height: calc(100vh - 112px);
  margin: 0;
  padding: 16px 20px;
  border: 1px solid var(--border);
  border-radius: 14px;
  background:
    radial-gradient(720px 360px at 8% -18%, rgba(15, 157, 88, 0.07), transparent 60%),
    radial-gradient(560px 280px at 100% 0%, rgba(15, 157, 88, 0.03), transparent 55%),
    linear-gradient(rgba(15, 157, 88, 0.025) 1px, transparent 1px),
    linear-gradient(90deg, rgba(15, 157, 88, 0.025) 1px, transparent 1px),
    #ffffff;
  background-size: auto, auto, 56px 56px, 56px 56px, auto;
  box-shadow: var(--shadow-card);
  color: var(--ink);
}

/* ---------------- 顶栏 ---------------- */

.wall-bar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 14px;
  flex-wrap: wrap;
}

.wall-id {
  display: flex;
  align-items: center;
  gap: 10px;
  min-width: 0;
}

.live {
  width: 7px;
  height: 7px;
  border-radius: 50%;
  background: var(--accent);
  box-shadow: 0 0 0 4px rgba(15, 157, 88, 0.12);
}

.live--warn {
  background: #f5b544;
  box-shadow: 0 0 0 4px rgba(245, 181, 68, 0.12);
}

.live--bad {
  background: #f04438;
  box-shadow: 0 0 0 4px rgba(255, 92, 92, 0.12);
}

.live--muted {
  background: var(--ink-faint);
  box-shadow: 0 0 0 4px rgba(16, 18, 22, 0.04);
}

.eyebrow {
  font-size: 11px;
  letter-spacing: 0.16em;
  color: var(--ink-faint);
}

.status-pill {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  height: 24px;
  padding: 0 10px;
  border: 1px solid var(--hairline);
  border-radius: 999px;
  font-size: 11.5px;
  color: var(--ink-dim);
}

.status-pill i {
  width: 5px;
  height: 5px;
  border-radius: 50%;
  background: currentColor;
}

.status-pill--ok {
  border-color: rgba(15, 157, 88, 0.25);
  background: rgba(15, 157, 88, 0.07);
  color: #0f9d58;
}

.status-pill--warn {
  border-color: rgba(245, 181, 68, 0.25);
  background: rgba(245, 181, 68, 0.07);
  color: #b45309;
}

.status-pill--bad {
  border-color: rgba(255, 92, 92, 0.25);
  background: rgba(255, 92, 92, 0.07);
  color: #c0392b;
}

.status-pill--muted {
  color: var(--ink-faint);
}

.wall-actions {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
}

.updated {
  font-size: 11px;
  color: var(--ink-faint);
}

.range-group {
  display: flex;
  padding: 2px;
  border: 1px solid var(--hairline);
  border-radius: 7px;
  background: #f4f6f5;
}

.range-chip {
  height: 28px;
  padding: 0 10px;
  border: 0;
  border-radius: 5px;
  background: transparent;
  color: var(--ink-faint);
  font-family: inherit;
  font-size: 12px;
  letter-spacing: 0;
}

.range-chip:hover {
  color: var(--ink-dim);
}

.range-chip--active {
  background: rgba(15, 157, 88, 0.12);
  color: var(--accent);
}

.range-chip:disabled {
  opacity: 0.45;
  cursor: not-allowed;
}

.date-range {
  display: flex;
  align-items: center;
  gap: 6px;
}

.date-input {
  height: 32px;
  padding: 0 9px;
  border: 1px solid var(--hairline);
  border-radius: 6px;
  background: #ffffff;
  color: var(--ink);
  font-size: 12px;
  color-scheme: light;
}

.date-input:focus {
  outline: none;
  border-color: rgba(15, 157, 88, 0.5);
}

.range-arrow {
  color: var(--ink-faint);
  font-size: 11px;
}

.apply-btn {
  height: 32px;
  padding: 0 14px;
  border: 1px solid var(--accent);
  border-radius: 6px;
  background: var(--accent);
  color: #ffffff;
  font-size: 13px;
  font-weight: 600;
}

.apply-btn:disabled {
  opacity: 0.45;
  cursor: not-allowed;
}

.wall-error {
  margin: 0;
  padding: 9px 12px;
  border-left: 2px solid #f04438;
  background: #fff1f0;
  color: #b42318;
  font-size: 12px;
}

/* ---------------- 告警条 ---------------- */

.alert-strip {
  display: grid;
  gap: 6px;
}

.alert-item {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 9px 12px;
  border: 1px solid rgba(245, 181, 68, 0.18);
  border-radius: 9px;
  background: rgba(245, 181, 68, 0.05);
}

.alert-item--bad {
  border-color: rgba(255, 92, 92, 0.22);
  background: rgba(255, 92, 92, 0.06);
}

.alert-level {
  flex: 0 0 auto;
  padding: 2px 7px;
  border-radius: 999px;
  background: #f2f4f3;
  color: var(--ink-dim);
  font-size: 10px;
}

.alert-copy {
  display: flex;
  align-items: baseline;
  gap: 8px;
  min-width: 0;
}

.alert-copy strong {
  font-size: 12px;
  font-weight: 600;
  white-space: nowrap;
}

.alert-copy small {
  overflow: hidden;
  color: var(--ink-dim);
  font-size: 11px;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.alert-link {
  margin-left: auto;
  color: var(--accent);
  font-size: 11px;
  white-space: nowrap;
}

/* ---------------- 指标 ---------------- */

.metrics {
  display: grid;
  grid-template-columns: minmax(280px, 2fr) repeat(5, minmax(0, 1fr));
  gap: 10px;
}

.hero-card,
.metric-card {
  border: 1px solid var(--hairline);
  border-radius: 11px;
  background: #ffffff;
  box-shadow: 0 1px 2px rgba(16, 18, 22, 0.04);
}

.hero-card {
  display: flex;
  align-items: center;
  gap: 12px;
  min-width: 0;
  padding: 12px 14px;
}

.hero-ring {
  position: relative;
  flex: 0 0 104px;
  width: 104px;
  height: 104px;
}

.hero-ring svg {
  width: 100%;
  height: 100%;
  transform: rotate(-90deg);
}

.ring-track {
  fill: none;
  stroke: #edf1ee;
  stroke-width: 8;
}

.ring-value {
  fill: none;
  stroke: var(--accent);
  stroke-width: 8;
  stroke-linecap: round;
  filter: drop-shadow(0 0 6px rgba(15, 157, 88, 0.28));
  transition: stroke-dasharray 0.6s cubic-bezier(0.22, 0.61, 0.36, 1);
}

.ring-center {
  position: absolute;
  inset: 0;
  display: grid;
  place-content: center;
  text-align: center;
}

.ring-center strong {
  font-size: 26px;
  line-height: 31px;
  font-weight: 600;
  font-variant-numeric: tabular-nums;
  letter-spacing: -0.02em;
}

.ring-center span {
  color: var(--ink-faint);
  font-size: 11px;
  letter-spacing: 0.12em;
}

.hero-copy {
  display: grid;
  gap: 7px;
  min-width: 0;
}

.kicker {
  display: inline-flex;
  align-items: center;
  gap: 5px;
  color: var(--ink-faint);
  font-size: 11.5px;
  letter-spacing: 0.1em;
  text-transform: uppercase;
}

.hero-stats {
  display: flex;
  gap: 10px;
}

.hero-stats div {
  display: grid;
  gap: 1px;
}

.hero-stats b {
  font-size: 19px;
  line-height: 23px;
  font-weight: 600;
  font-variant-numeric: tabular-nums;
}

.hero-stats small {
  color: var(--ink-faint);
  font-size: 11px;
}

.hero-note {
  overflow: hidden;
  color: var(--ink-faint);
  font-size: 11px;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.metric-card {
  display: flex;
  flex-direction: column;
  gap: 6px;
  min-width: 0;
  padding: 12px 13px;
}

.metric-top {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 6px;
}

.metric-icon {
  color: var(--ink-faint);
  font-size: 16px;
}

.metric-value {
  overflow: hidden;
  font-size: 24px;
  line-height: 29px;
  font-weight: 600;
  font-variant-numeric: tabular-nums;
  letter-spacing: -0.01em;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.metric-note {
  overflow: hidden;
  color: var(--ink-faint);
  font-size: 11px;
  text-overflow: ellipsis;
  white-space: nowrap;
}

/* ---------------- 图表与失败原因 ---------------- */

.dashboard {
  display: grid;
  grid-template-columns: minmax(0, 2.1fr) minmax(320px, 1fr);
  gap: 12px;
  flex: 1;
  min-height: 0;
  align-items: stretch;
}

.panel {
  border: 1px solid var(--hairline);
  border-radius: 12px;
  background: #ffffff;
  box-shadow: 0 1px 2px rgba(16, 18, 22, 0.04);
}

.chart-panel {
  display: flex;
  flex-direction: column;
  min-height: 390px;
  padding: 15px 18px 10px;
}

.fail-panel {
  display: flex;
  flex-direction: column;
  min-height: 390px;
  height: 100%;
  padding: 15px 18px;
}

.panel-head {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 12px;
  margin-bottom: 8px;
}

.panel-head h2 {
  margin: 3px 0 0;
  font-size: 16px;
  font-weight: 600;
}

.panel-count {
  color: var(--ink-faint);
  font-size: 12px;
}

.legend {
  display: flex;
  gap: 14px;
  padding-top: 4px;
  color: var(--ink-faint);
  font-size: 11px;
}

.legend span {
  display: inline-flex;
  align-items: center;
  gap: 6px;
}

.legend-bar {
  width: 7px;
  height: 7px;
  border-radius: 2px;
  background: rgba(15, 157, 88, 0.55);
}

.legend-line {
  width: 14px;
  height: 2px;
  border-radius: 2px;
  background: var(--accent);
}

.legend-dash {
  width: 14px;
  height: 0;
  border-top: 2px dashed rgba(15, 157, 88, 0.5);
}

.chart-shell {
  position: relative;
  flex: 1;
  min-height: 300px;
}

.chart {
  display: block;
  width: 100%;
  height: 100%;
  overflow: visible;
}

.chart-grid line {
  stroke: #eef1f3;
  stroke-width: 1;
  vector-effect: non-scaling-stroke;
}

.chart-bars rect {
  fill: url(#barFill);
  transform-box: fill-box;
  transform-origin: bottom;
  animation: bar-rise 0.55s cubic-bezier(0.22, 0.61, 0.36, 1) both;
}

@keyframes bar-rise {
  from {
    opacity: 0;
    transform: scaleY(0.02);
  }
  to {
    opacity: 1;
    transform: scaleY(1);
  }
}

.chart-lines polyline {
  fill: none;
  stroke: var(--accent);
  stroke-width: 2.5;
  stroke-linecap: round;
  stroke-linejoin: round;
  vector-effect: non-scaling-stroke;
  stroke-dasharray: 1;
  stroke-dashoffset: 1;
  animation: line-draw 0.9s cubic-bezier(0.4, 0, 0.2, 1) forwards;
}

.chart-lines .chart-bridge {
  stroke-width: 2;
  stroke-dasharray: 5 5;
  stroke-dashoffset: 0;
  opacity: 0.42;
  animation: bridge-in 0.5s ease 0.35s both;
}

@keyframes bridge-in {
  from {
    opacity: 0;
  }
  to {
    opacity: 0.42;
  }
}

@keyframes line-draw {
  to {
    stroke-dashoffset: 0;
  }
}

.chart-hits rect {
  fill: transparent;
  cursor: crosshair;
}

.chart-hits rect:hover {
  fill: rgba(15, 157, 88, 0.05);
}

.chart-point {
  position: absolute;
  z-index: 2;
  width: 8px;
  height: 8px;
  margin: -4px 0 0 -4px;
  border: 2px solid #ffffff;
  border-radius: 50%;
  background: var(--accent);
  box-shadow: 0 1px 5px rgba(15, 157, 88, 0.35);
  cursor: crosshair;
  animation: point-in 0.3s ease both;
}

@keyframes point-in {
  from {
    opacity: 0;
    transform: scale(0.4);
  }
  to {
    opacity: 1;
    transform: scale(1);
  }
}

.y-axis {
  position: absolute;
  top: 0;
  bottom: 0;
  width: 44px;
  pointer-events: none;
  color: var(--ink-faint);
  font-size: 10.5px;
}

.y-axis span {
  position: absolute;
  transform: translateY(-50%);
  white-space: nowrap;
}

.y-axis--left {
  left: 0;
  text-align: left;
}

.y-axis--right {
  right: 0;
  text-align: right;
}

.x-axis {
  position: absolute;
  right: 0;
  bottom: 0;
  left: 0;
  height: 18px;
  color: var(--ink-faint);
  font-size: 10.5px;
}

.x-axis span {
  position: absolute;
  transform: translateX(-50%);
  white-space: nowrap;
}

.chart-empty {
  position: absolute;
  inset: 0;
  display: grid;
  place-content: center;
  margin: 0;
  color: var(--ink-faint);
  font-size: 12px;
}

.chart-tip {
  position: absolute;
  z-index: 3;
  display: grid;
  gap: 2px;
  min-width: 112px;
  padding: 8px 10px;
  border: 1px solid #cfe7da;
  border-radius: 8px;
  background: #ffffff;
  box-shadow: 0 10px 30px rgba(16, 18, 22, 0.12);
  pointer-events: none;
  transform: translate(-50%, -112%);
}

.chart-tip strong {
  color: var(--ink);
  font-size: 11px;
  font-weight: 600;
}

.chart-tip span {
  color: var(--ink-dim);
  font-size: 10px;
}

.fail-list {
  display: flex;
  flex-direction: column;
  gap: 14px;
  max-height: 220px;
  margin: 8px 0 0;
  padding: 0 4px 0 0;
  overflow-y: auto;
  list-style: none;
  scrollbar-width: thin;
  scrollbar-color: #c9d4ce transparent;
}

.fail-list::-webkit-scrollbar {
  width: 6px;
}

.fail-list::-webkit-scrollbar-thumb {
  border-radius: 999px;
  background: #c9d4ce;
}

.fail-list::-webkit-scrollbar-track {
  background: transparent;
}

.fail-summary {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: 8px;
  margin: 2px 0 4px;
  padding: 10px 0;
  border-top: 1px solid var(--hairline);
  border-bottom: 1px solid var(--hairline);
}

.quality-split {
  margin: 10px 0 2px;
}

.quality-track {
  display: flex;
  height: 6px;
  overflow: hidden;
  border-radius: 999px;
  background: #eef1f3;
}

.quality-ok {
  background: var(--accent);
}

.quality-bad {
  background: #f04438;
}

.quality-labels {
  display: flex;
  justify-content: space-between;
  margin-top: 5px;
  color: var(--ink-faint);
  font-size: 10px;
}

.fail-summary div {
  display: grid;
  gap: 1px;
}

.fail-summary strong {
  font-size: 22px;
  line-height: 27px;
  font-weight: 600;
  font-variant-numeric: tabular-nums;
}

.fail-summary span {
  color: var(--ink-faint);
  font-size: 11px;
}

.fail-note {
  margin: auto 0 0;
  padding-top: 10px;
  color: var(--ink-faint);
  font-size: 11px;
  line-height: 17px;
}

.fail-trend {
  display: flex;
  flex: 0 0 auto;
  flex-direction: column;
  gap: 8px;
  min-height: 0;
  margin-top: 8px;
}

.fail-trend-head {
  display: flex;
  align-items: baseline;
  justify-content: space-between;
  gap: 10px;
  color: var(--ink-faint);
  font-size: 11px;
}

.fail-trend-bars {
  display: flex;
  flex: 0 0 92px;
  align-items: flex-end;
  gap: 3px;
  height: 92px;
  min-height: 0;
  padding-top: 4px;
  border-bottom: 1px solid var(--hairline);
}

.fail-day {
  display: flex;
  flex: 1;
  align-items: flex-end;
  height: 100%;
  min-width: 0;
}

.fail-day i {
  display: block;
  width: 100%;
  min-height: 2px;
  border-radius: 2px 2px 0 0;
  background: linear-gradient(180deg, #ffb08f, #f04438);
  opacity: 0.9;
}

.fail-day i.is-zero {
  background: #eef1f3;
  opacity: 1;
}

.fail-observations {
  margin-top: 10px;
  padding-top: 10px;
  border-top: 1px solid var(--hairline);
}

.fail-observations .kicker {
  margin-bottom: 4px;
}

.fail-observations ul {
  margin: 4px 0 0;
  padding-left: 16px;
  color: var(--ink-dim);
  font-size: 11px;
  line-height: 18px;
}

.fail-observations li::marker {
  color: var(--accent);
}

.fail-row {
  display: grid;
  gap: 6px;
}

.fail-top {
  display: flex;
  align-items: baseline;
  justify-content: space-between;
  gap: 8px;
  color: var(--ink-dim);
  font-size: 13px;
}

.fail-top b {
  color: var(--ink);
  font-weight: 600;
}

.fail-track {
  height: 5px;
  border-radius: 999px;
  background: #eef1f3;
  overflow: hidden;
}

.fail-track i {
  display: block;
  height: 100%;
  border-radius: 999px;
  background: linear-gradient(90deg, #ff9b6b, #f04438);
  transform-origin: left;
  animation: bar-grow 0.5s ease both;
}

@keyframes bar-grow {
  from {
    transform: scaleX(0.02);
  }
  to {
    transform: scaleX(1);
  }
}

.fail-empty {
  display: grid;
  flex: 1;
  place-content: center;
  justify-items: center;
  gap: 6px;
  margin-top: 8px;
  padding: 20px;
  border: 1px dashed #cfe7da;
  border-radius: 10px;
  background: rgba(15, 157, 88, 0.04);
  text-align: center;
}

.ok-mark {
  display: grid;
  place-items: center;
  width: 34px;
  height: 34px;
  border-radius: 50%;
  background: rgba(15, 157, 88, 0.12);
  color: var(--accent);
  font-size: 18px;
}

.fail-empty strong {
  font-size: 13px;
}

.fail-empty small {
  color: var(--ink-faint);
  font-size: 11px;
}

.mono {
  font-family: ui-monospace, "SF Mono", Menlo, Consolas, monospace;
}

@media (max-width: 1180px) {
  .metrics {
    grid-template-columns: repeat(3, minmax(0, 1fr));
  }

  .hero-card {
    grid-column: 1 / -1;
  }

  .dashboard {
    grid-template-columns: minmax(0, 1fr);
  }
}

@media (max-width: 760px) {
  .wall {
    padding: 12px;
  }

  .metrics {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }

  .hero-card {
    grid-column: 1 / -1;
  }

  .wall-actions {
    width: 100%;
  }

  .updated {
    display: none;
  }

  .date-range {
    flex: 1;
  }

  .date-input {
    flex: 1;
    min-width: 0;
  }
}

@media (prefers-reduced-motion: reduce) {
  .chart-bars rect,
  .chart-lines polyline,
  .chart-point,
  .fail-track i {
    animation: none;
  }

  .chart-lines polyline {
    stroke-dashoffset: 0;
  }

  .ring-value {
    transition: none;
  }
}
</style>
