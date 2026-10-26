// 投递台账：按状态筛选、关键词搜索、游标分页；点击卡片进入投递详情。
// 数据全部来自 /applications，前端只负责展示和组装筛选条件。
const { request, getTokens, clearTokens } = require('../../utils/request')
const { getContentTop } = require('../../utils/layout')
const { syncTabBar } = require('../../utils/tabbar')
const { STATUS_TEXT, STATUS_CLASS } = require('../../utils/status')
const { decorateTask } = require('../../utils/task')

const ACTIVE_STATUSES = 'APPLIED,VIEWED,ASSESSMENT,TECH1,TECH2,HR,OFFER,NO_RESPONSE'
const ENDED_STATUSES = 'ACCEPTED,REJECTED,DECLINED,WITHDRAWN'
const FILTERS = [
  { key: 'ALL', label: '全部', status: '' },
  { key: 'ACTIVE', label: '进行中', status: ACTIVE_STATUSES },
  { key: 'ENDED', label: '已结束', status: ENDED_STATUSES },
]

function countByStatus(counts, statusCsv) {
  if (!statusCsv) {
    return Object.keys(counts).reduce((sum, key) => sum + Number(counts[key] || 0), 0)
  }
  return statusCsv.split(',').reduce((sum, key) => sum + Number(counts[key] || 0), 0)
}

function mapApplication(app, index) {
  const changed = Number(app.days_since_change) || 0
  const nextTask = app.next_task ? decorateTask(app.next_task) : null
  let action = changed === 0 ? '今天有更新' : `${changed} 天前更新`
  let actionClass = 'muted'
  if (nextTask) {
    action = `${nextTask.label} · ${nextTask.badgeText}`
    actionClass = nextTask.badgeClass
  }
  return {
    id: app.id,
    initial: (app.company || '岗').slice(0, 1),
    tone: ['blue', 'orange', 'green'][index % 3],
    company: app.company || '未命名公司',
    meta: `${app.title || '岗位待解析'}${app.city ? ' · ' + app.city : ''}`,
    statusText: STATUS_TEXT[app.current_status] || app.current_status,
    statusClass: STATUS_CLASS[app.current_status] || 'neutral',
    score: app.match_score === null || app.match_score === undefined ? '—' : app.match_score,
    action,
    actionClass,
  }
}

Page({
  data: {
    contentTop: 64,
    pageAnim: 'a', // 'a' / 'b' 交替触发页面淡入动画
    transitionMask: false, // 切页间隙的加载遮罩
    filters: FILTERS.map(item => Object.assign({}, item, { count: 0 })),
    activeFilter: 'ALL',
    search: '',
    apps: [],
    total: 0,
    displayText: '',
    cursor: '',
    hasMore: false,
    loading: true,
    error: '',
  },

  onLoad() {
    this.setData({ contentTop: getContentTop() })
    this.searchTimer = null
  },

  onShow() {
    syncTabBar(this, 1)
    // 每次进入页面重播一次淡入过渡，让 tab 切换更平滑
    this.setData({ pageAnim: this.data.pageAnim === 'a' ? 'b' : 'a' })
    if (!getTokens()) {
      wx.reLaunch({ url: '/pages/login/index' })
      return
    }
    this.load(true)
  },

  onPullDownRefresh() {
    this.load(true).then(() => wx.stopPullDownRefresh())
  },

  onReachBottom() {
    if (this.data.hasMore && !this.data.loading) {
      this.load(false)
    }
  },

  onUnload() {
    if (this.searchTimer) clearTimeout(this.searchTimer)
  },

  setFilter(event) {
    const key = event.currentTarget.dataset.filter
    if (key === this.data.activeFilter) return
    this.setData({ activeFilter: key })
    this.load(true)
  },

  /**
   * 搜索走后端 q 参数，输入停止 350ms 再请求，避免每敲一个字都打接口。
   */
  onSearch(event) {
    this.setData({ search: event.detail.value })
    if (this.searchTimer) clearTimeout(this.searchTimer)
    this.searchTimer = setTimeout(() => {
      this.load(true)
    }, 350)
  },

  /** 清空搜索词并立即刷新列表。 */
  clearSearch() {
    if (!this.data.search) return
    this.setData({ search: '' })
    if (this.searchTimer) clearTimeout(this.searchTimer)
    this.load(true)
  },

  load(reset) {
    const filter = this.data.filters.find(item => item.key === this.data.activeFilter) || this.data.filters[0]
    const cursor = reset ? '' : this.data.cursor
    let url = '/applications?limit=20'
    if (filter.status) url += `&status=${encodeURIComponent(filter.status)}`
    if (this.data.search.trim()) url += `&q=${encodeURIComponent(this.data.search.trim())}`
    if (cursor) url += `&cursor=${encodeURIComponent(cursor)}`

    this.setData({ loading: true, error: '' })
    return request(url)
      .then(data => {
        const counts = data.counts || {}
        const filters = this.data.filters.map(item =>
          Object.assign({}, item, { count: countByStatus(counts, item.status) })
        )
        const mapped = (data.items || []).map(mapApplication)
        const apps = reset ? mapped : this.data.apps.concat(mapped)
        const total = countByStatus(counts, filter.status)
        this.setData({
          filters,
          apps,
          total,
          cursor: data.next_cursor || '',
          hasMore: Boolean(data.next_cursor),
          displayText: `显示 ${apps.length} / ${total} · ${data.next_cursor ? '上拉加载更多' : '没有更多了'}`,
          loading: false,
        })
      })
      .catch(err => {
        this.setData({ loading: false })
        if (err.status === 401) {
          clearTokens()
          wx.reLaunch({ url: '/pages/login/index' })
          return
        }
        this.setData({ error: err.message || '投递加载失败' })
      })
  },

  loadMore() {
    if (this.data.hasMore && !this.data.loading) {
      this.load(false)
    }
  },

  retry() {
    this.load(true)
  },

  showFilterHint() {
    wx.showToast({ title: '可按状态、岗位族和时间筛选', icon: 'none' })
  },

  goDetail(event) {
    const id = event.currentTarget.dataset.id
    wx.navigateTo({ url: `/pages/application-detail/index?id=${id}` })
  },

  goToday() {
    wx.switchTab({ url: '/pages/today/index' })
  },

  goImport() {
    wx.navigateTo({ url: '/pages/jobs/index' })
  },
})
