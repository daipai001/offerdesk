// 首页：今日待办、逾期任务与进行中投递。
// 数据全部来自后端：/me、/tasks/today、/applications；不再使用 mock 数据。
const { request, getTokens, clearTokens, assetUrl } = require('../../utils/request')
const { getContentTop } = require('../../utils/layout')
const { syncTabBar } = require('../../utils/tabbar')
const { decorateTask, taskDetailUrl } = require('../../utils/task')
const { STATUS_TEXT, STATUS_CLASS } = require('../../utils/status')

const WEEKDAYS = ['SUN', 'MON', 'TUE', 'WED', 'THU', 'FRI', 'SAT']
const MONTHS = ['JAN', 'FEB', 'MAR', 'APR', 'MAY', 'JUN', 'JUL', 'AUG', 'SEP', 'OCT', 'NOV', 'DEC']

function greeting() {
  const hour = new Date().getHours()
  if (hour < 12) return '早上好'
  if (hour < 18) return '下午好'
  return '晚上好'
}

function dateText() {
  const now = new Date()
  return `${WEEKDAYS[now.getDay()]} · ${now.getDate()} ${MONTHS[now.getMonth()]}`
}

function heroLines(pending, overdue) {
  if (!pending) {
    return { line1: '今天没有必须完成的任务', line2: '没有逾期任务' }
  }
  return {
    line1: `${pending - overdue} 件 今天必须做完`,
    line2: overdue ? `${overdue} 件已经拖了一天` : '没有逾期任务',
  }
}

function mapTask(task) {
  const decorated = decorateTask(task)
  return {
    id: decorated.id,
    type: decorated.type,
    company: decorated.company,
    applicationId: decorated.applicationId,
    jobId: decorated.jobId,
    planAt: decorated.planAt,
    overdueDays: decorated.overdueDays,
    tone: decorated.tone,
    icon: decorated.icon,
    title: decorated.company,
    meta: `${decorated.label} · ${decorated.desc}`,
    badgeText: decorated.badgeText,
    badgeClass: decorated.badgeClass,
  }
}

function mapApplication(app, index) {
  const changed = Number(app.days_since_change) || 0
  return {
    id: app.id,
    initial: (app.company || '岗').slice(0, 1),
    tone: ['blue', 'orange', 'green'][index % 3],
    company: app.company || '未命名公司',
    meta: `${app.title || '岗位待解析'} · ${changed === 0 ? '今天有更新' : `${changed} 天前更新`}`,
    statusText: STATUS_TEXT[app.current_status] || app.current_status,
    statusClass: STATUS_CLASS[app.current_status] || 'neutral',
  }
}

Page({
  data: {
    contentTop: 64, // 顶部内容起点：胶囊按钮底部 + 8px
    pageAnim: 'a', // 'a' / 'b' 交替触发页面淡入动画
    transitionMask: false, // 切页间隙的加载遮罩
    dateText: '',
    greeting: '',
    nickname: '',
    avatarText: '我',
    avatarUrl: '',
    summary: { pending: 0, overdue: 0 },
    activeCount: 0,
    heroLine1: '',
    heroLine2: '',
    tasks: [],
    apps: [],
    isEmpty: false,
    loading: true,
    loaded: false, // 首屏是否已成功加载，用于区分骨架屏和静默刷新
    error: '',
    guide: {
      visible: false,
      doneCount: 0,
      resumeDone: false,
      jobDone: false,
      appDone: false,
    },
  },

  onLoad() {
    this.setData({ contentTop: getContentTop(), greeting: greeting(), dateText: dateText() })
  },

  onShow() {
    syncTabBar(this, 0)
    // 每次进入页面重播一次淡入过渡，让 tab 切换更平滑
    this.setData({ pageAnim: this.data.pageAnim === 'a' ? 'b' : 'a' })
    if (!getTokens()) {
      wx.reLaunch({ url: '/pages/login/index' })
      return
    }
    // 「我的 → 新手引导」会写入 force 标记，这里先立即展示，避免等接口回来才出现
    if (wx.getStorageSync('offerdesk.guideForce') === true) {
      this.setData({ 'guide.visible': true })
    }
    // 已经加载过就静默刷新，不再切回骨架屏，避免切换 tab 时闪一下
    this.loadData({ silent: this.data.loaded })
  },

  onPullDownRefresh() {
    this.loadData({ silent: true }).then(() => wx.stopPullDownRefresh())
  },

  /**
   * 并行拉取首页三块数据，任何一块 401 都回到登录页。
   * silent=true 时保留当前内容刷新，失败只 toast，不把页面切回加载态。
   */
  loadData(options) {
    const silent = Boolean(options && options.silent)
    if (silent) {
      this.setData({ error: '' })
    } else {
      this.setData({ loading: true, error: '' })
    }
    return Promise.all([
      request('/me'),
      request('/tasks/today?include_overdue=true'),
      request('/applications?limit=3'),
    ])
      .then(([me, today, applications]) => {
        const nickname = me.nickname || '同学'
        const summary = today.summary || { pending: 0, overdue: 0 }
        const lines = heroLines(Number(summary.pending) || 0, Number(summary.overdue) || 0)
        const counts = me.counts || {}
        const jobs = Number(counts.jobs) || 0
        const applicationsCount = Number(counts.applications) || 0
        const activeApplications = Number(counts.active_applications) || 0
        const resumeItems = Number(counts.resume_items) || 0
        const guideDone = [resumeItems > 0, jobs > 0, applicationsCount > 0]
          .filter(Boolean).length
        const guideHidden = wx.getStorageSync('offerdesk.guideHidden') === true
        // 「我的 → 新手引导」会设置 force，允许在有数据时重新查看进度卡。
        const guideForce = wx.getStorageSync('offerdesk.guideForce') === true
        this.setData({
          nickname,
          avatarText: nickname.slice(0, 1),
          avatarUrl: assetUrl(me.avatar_url),
          summary,
          activeCount: activeApplications,
          heroLine1: lines.line1,
          heroLine2: lines.line2,
          tasks: (today.items || []).map(mapTask),
          apps: (applications.items || []).map(mapApplication),
          isEmpty: jobs === 0,
          guide: {
            visible: guideForce || (!guideHidden && guideDone < 3),
            doneCount: guideDone,
            resumeDone: resumeItems > 0,
            jobDone: jobs > 0,
            appDone: applicationsCount > 0,
          },
          loading: false,
          loaded: true,
        })
        // force 只生效一次，读完就清掉，避免引导永久被强制展示
        if (guideForce) {
          wx.removeStorageSync('offerdesk.guideForce')
        }
      })
      .catch(err => {
        this.setData({ loading: false })
        if (err.status === 401) {
          clearTokens()
          wx.reLaunch({ url: '/pages/login/index' })
          return
        }
        // 静默刷新失败时保留旧内容，避免整页被错误态顶掉
        if (silent && this.data.loaded) {
          wx.showToast({ title: '刷新失败，请稍后重试', icon: 'none' })
          return
        }
        this.setData({ error: err.message || '首页加载失败' })
      })
  },

  handleTaskTap(event) {
    const id = event.currentTarget.dataset.id
    const task = this.data.tasks.find(item => item.id === id)
    if (!task) return
    wx.navigateTo({ url: taskDetailUrl(task) })
  },

  goMe() {
    wx.switchTab({ url: '/pages/me/index' })
  },

  goJobs() {
    wx.navigateTo({ url: '/pages/jobs/index' })
  },

  goResume() {
    wx.navigateTo({ url: '/pages/resume/index' })
  },

  /** 收起新手引导，只在本地记住，不影响业务流程。 */
  hideGuide() {
    wx.setStorageSync('offerdesk.guideHidden', true)
    wx.removeStorageSync('offerdesk.guideForce')
    this.setData({ 'guide.visible': false })
  },

  goApplications() {
    wx.switchTab({ url: '/pages/applications/index' })
  },

  goApplication(event) {
    const id = event.currentTarget.dataset.id
    if (id) {
      wx.navigateTo({ url: `/pages/application-detail/index?id=${id}` })
      return
    }
    this.goApplications()
  },

  goTasks() {
    wx.navigateTo({ url: '/pages/tasks/index' })
  },
})
