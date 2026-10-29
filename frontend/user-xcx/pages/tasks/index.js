// 任务中心：待处理与已完成两个页签。
// 数据来自 /tasks/pending、/tasks/done，完成/跳过通过 PATCH /tasks/{id} 回写。
const { request, getTokens, clearTokens } = require('../../utils/request')
const { getContentTop } = require('../../utils/layout')
const { decorateTask, taskDetailUrl } = require('../../utils/task')

Page({
  data: {
    contentTop: 64,
    filter: 'OPEN',
    tasks: [],
    loading: true,
    error: '',
  },

  onLoad() {
    this.setData({ contentTop: getContentTop() })
  },

  onShow() {
    if (!getTokens()) {
      wx.reLaunch({ url: '/pages/login/index' })
      return
    }
    this.load()
  },

  onPullDownRefresh() {
    this.load().then(() => wx.stopPullDownRefresh())
  },

  setFilter(event) {
    const filter = event.currentTarget.dataset.filter
    if (filter === this.data.filter) return
    this.setData({ filter })
    this.load()
  },

  /**
   * 待处理用 pending，已完成用 done；已完成任务统一显示绿色完成标签。
   */
  load() {
    this.setData({ loading: true, error: '' })
    const seq = (this.loadSeq || 0) + 1
    this.loadSeq = seq
    const path = this.data.filter === 'DONE' ? '/tasks/done' : '/tasks/pending'
    return request(path)
      .then(data => {
        if (seq !== this.loadSeq) return
        const tasks = (data.items || []).map(item => {
          const decorated = decorateTask(item)
          if (this.data.filter === 'DONE') {
            decorated.badgeText = '已完成'
            decorated.badgeClass = 'green'
          }
          return decorated
        })
        this.setData({ tasks, loading: false })
      })
      .catch(err => {
        if (seq !== this.loadSeq) return
        this.setData({ loading: false })
        if (err.status === 401) {
          clearTokens()
          wx.reLaunch({ url: '/pages/login/index' })
          return
        }
        this.setData({ error: err.message || '任务加载失败' })
      })
  },

  handleTaskTap(event) {
    const id = event.currentTarget.dataset.id
    if (this.data.filter === 'DONE') {
      wx.showToast({ title: '这条任务已完成', icon: 'none' })
      return
    }
    const task = this.data.tasks.find(item => item.id === id)
    if (!task) return
    wx.navigateTo({ url: taskDetailUrl(task) })
  },

  completeTask(event) {
    const id = event.currentTarget.dataset.id
    const task = this.data.tasks.find(item => item.id === id)
    if (task && task.type === 'DEADLINE') {
      if (task.jobId) {
        wx.navigateTo({ url: `/pages/job-detail/index?id=${task.jobId}` })
      } else {
        wx.showToast({ title: '请先记录投递或跳过这条任务', icon: 'none' })
      }
      return
    }
    this.updateTask(id, 'DONE')
  },

  updateTask(id, action) {
    request(`/tasks/${id}`, { method: 'PATCH', data: { action } })
      .then(() => {
        wx.showToast({ title: action === 'DONE' ? '任务已标记完成' : '已跳过', icon: 'success' })
        this.load()
      })
      .catch(err => wx.showToast({ title: err.message || '操作失败', icon: 'none' }))
  },

  goBack() {
    const pages = getCurrentPages()
    if (pages.length > 1) {
      wx.navigateBack()
      return
    }
    wx.switchTab({ url: '/pages/today/index' })
  },

  goJobs() {
    wx.navigateTo({ url: '/pages/jobs/index' })
  },
})
