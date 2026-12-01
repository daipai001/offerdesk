// 看板：投递漏斗、来源分布与处理入口。
// 所有数字来自 GET /stats/overview，前端只做展示映射，不再内置示例统计。
const { request, getTokens, clearTokens } = require('../../utils/request')
const { getContentTop } = require('../../utils/layout')
const { syncTabBar } = require('../../utils/tabbar')

const FUNNEL_META = [
  { key: 'APPLIED', label: '投递' },
  { key: 'VIEWED', label: '已查看' },
  { key: 'ASSESSMENT', label: '笔试' },
  { key: 'INTERVIEW', label: '面试' },
  { key: 'OFFER', label: 'Offer' },
]

const CHANNEL_TEXT = {
  BOSS: 'Boss',
  OFFICIAL: '官网',
  REFERRAL: '内推',
  GROUP: '群内',
  OTHER: '其他',
}

/** Wilson 95% 区间；样本不足时由调用方只显示绝对数。 */
function wilson(k, n) {
  if (!n) return [0, 0]
  const p = k / n
  const z = 1.96
  const denom = 1 + (z * z) / n
  const center = (p + (z * z) / (2 * n)) / denom
  const margin = (z * Math.sqrt((p * (1 - p)) / n + (z * z) / (4 * n * n))) / denom
  return [
    Math.round(Math.max(0, center - margin) * 100),
    Math.round(Math.min(1, center + margin) * 100),
  ]
}

Page({
  data: {
    contentTop: 64,
    pageAnim: 'a', // 'a' / 'b' 交替触发页面淡入动画
    transitionMask: false, // 切页间隙的加载遮罩
    loading: true,
    loaded: false, // 首屏加载完成后切页只做静默刷新，避免骨架屏闪一下
    error: '',
    empty: false,
    stats: { jobs: 0, active: 0, tasks: 0, stashed: 0 },
    funnel: [],
    channels: [],
    total: 0,
    maturedTotal: 0,
    maturedInterviewRate: '—',
    maturedOfferRate: '—',
  },

  onLoad() {
    this.initLayout()
  },

  onShow() {
    syncTabBar(this, 2)
    // 每次进入页面重播一次淡入过渡，让 tab 切换更平滑
    this.setData({ pageAnim: this.data.pageAnim === 'a' ? 'b' : 'a' })
    if (!getTokens()) {
      wx.reLaunch({ url: '/pages/login/index' })
      return
    }
    this.load({ silent: this.data.loaded })
  },

  /** 自定义导航栏需要避让状态栏和右上角胶囊。 */
  initLayout() {
    this.setData({ contentTop: getContentTop() })
  },

  /** silent=true 时保留现有看板，仅刷新数据，避免切 tab 时闪骨架屏。 */
  load(options) {
    const silent = Boolean(options && options.silent)
    if (silent) {
      this.setData({ error: '' })
    } else {
      this.setData({ loading: true, error: '' })
    }
    const seq = (this.loadSeq || 0) + 1
    this.loadSeq = seq
    return request('/stats/overview')
      .then(data => {
        if (seq !== this.loadSeq) return
        this.applyOverview(data)
      })
      .catch(err => {
        if (seq !== this.loadSeq) return
        if (err.status === 401) {
          clearTokens()
          wx.reLaunch({ url: '/pages/login/index' })
          return
        }
        this.setData({ loading: false })
        if (silent && this.data.loaded) {
          wx.showToast({ title: '刷新失败，请稍后重试', icon: 'none' })
          return
        }
        this.setData({ error: err.message || '看板加载失败' })
      })
  },

  /** 把接口返回的阶段/渠道计数转换成带宽度和转化率的展示模型。 */
  applyOverview(data) {
    const counts = data.counts || {}
    const total = Number(data.total) || 0
    const funnelSource = Array.isArray(data.funnel) ? data.funnel : []
    const channelSource = Array.isArray(data.channels) ? data.channels : []

    const funnel = FUNNEL_META.map(meta => {
      const hit = funnelSource.find(item => item.key === meta.key)
      return { key: meta.key, label: meta.label, count: hit ? Number(hit.count) || 0 : 0 }
    })
    funnel.forEach((item, index) => {
      item.width = total ? Math.max(Math.round((item.count / total) * 100), item.count > 0 ? 2 : 0) : 0
      if (total >= 10) {
        const [low, high] = wilson(item.count, total)
        item.rate = `${item.count}/${total} · ${Math.round((item.count / total) * 100)}% (${low}-${high}%)`
      } else {
        item.rate = `${item.count} 份 · 样本不足`
      }
    })

    const channels = channelSource
      .filter(item => Number(item.count) > 0)
      .map(item => ({
        label: CHANNEL_TEXT[item.channel] || item.channel,
        count: Number(item.count) || 0,
      }))
    const maxChannel = channels.reduce((max, item) => Math.max(max, item.count), 0)
    channels.forEach(item => {
      item.width = maxChannel ? Math.max(Math.round((item.count / maxChannel) * 100), 2) : 0
    })

    const matured = data.matured || {}
    const maturedTotal = Number(matured.total) || 0
    const maturedInterviewRate = maturedTotal
      ? `${Math.round((Number(matured.interview_rate) || 0) * 100)}%`
      : '—'
    const maturedOfferRate = maturedTotal
      ? `${Math.round((Number(matured.offer_rate) || 0) * 100)}%`
      : '—'

    this.setData({
      loading: false,
      loaded: true,
      error: '',
      empty: total === 0,
      total,
      funnel,
      channels,
      maturedTotal,
      maturedInterviewRate,
      maturedOfferRate,
      stats: {
        jobs: Number(counts.jobs) || 0,
        active: Number(counts.active_applications) || 0,
        tasks: Number(counts.pending_tasks) || 0,
        stashed: Number(counts.stashed_jobs) || 0,
      },
    })
  },

  goTasks() {
    wx.navigateTo({ url: '/pages/tasks/index' })
  },

  goJobs() {
    // 直接落到「暂存岗」筛选，和卡片文案一致
    wx.navigateTo({ url: '/pages/jobs/index?filter=STASHED' })
  },

  goResume() {
    wx.navigateTo({ url: '/pages/resume/index' })
  },

  goCareer() {
    wx.navigateTo({ url: '/pages/career/index' })
  },

  goApplications() {
    wx.switchTab({ url: '/pages/applications/index' })
  },

  goReview() {
    wx.showToast({ title: '在投递详情里记录面试复盘', icon: 'none' })
    wx.switchTab({ url: '/pages/applications/index' })
  },
})
