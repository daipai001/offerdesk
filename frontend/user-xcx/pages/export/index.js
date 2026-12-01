// 数据导出：选择格式、生成、下载并转发。
// 文件由后端同步生成，保留 24 小时；下载需要带 access_token。
const { request, getTokens, clearTokens, refreshTokens, BASE_URL } = require('../../utils/request')
const { getContentTop } = require('../../utils/layout')

const FORMATS = [
  { key: 'JSON', label: 'JSON', desc: '完整关系快照' },
  { key: 'CSV', label: 'CSV', desc: '岗位与投递摘要' },
]
const SCOPES = [
  { key: 'ALL', label: '全部数据', desc: '岗位、简历、投递、任务和职业画像' },
  { key: 'JOBS', label: '岗位与简历', desc: '岗位、来源、要求、匹配报告和简历数据' },
  { key: 'APPLICATIONS', label: '投递与面试', desc: '投递、状态事件、面试、复盘和跟进任务' },
]
const EXPORT_STATUS = {
  RUNNING: '生成中',
  DONE: '已完成',
  FAILED: '失败',
  EXPIRED: '已过期',
  DELIVERED: '已转发',
}

Page({
  data: {
    contentTop: 64,
    formats: FORMATS,
    scopes: SCOPES,
    scope: 'ALL',
    format: 'JSON',
    exporting: false,
    downloading: false,
    task: null,
    history: [],
    historyLoading: false,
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
    // 页面从后台回来时继续轮询未完成的任务。
    if (this.data.task && this.data.task.status === 'RUNNING') {
      this.setData({ exporting: true })
      this.startPolling(this.data.task.export_id)
    }
    this.loadHistory()
  },

  onUnload() {
    this.clearPolling()
  },

  /** 读取导出历史，展示成功、失败和已过期的任务。 */
  loadHistory() {
    if (this.data.historyLoading) return
    this.setData({ historyLoading: true })
    request('/exports')
      .then(data => {
        const history = (data.items || []).map(item => Object.assign({}, item, {
          statusText: EXPORT_STATUS[item.status] || item.status,
          createdText: String(item.created_at || '').slice(0, 10),
        }))
        this.setData({ history, historyLoading: false })
      })
      .catch(err => {
        this.setData({ historyLoading: false })
        if (err.status === 401) {
          clearTokens()
          wx.reLaunch({ url: '/pages/login/index' })
        }
      })
  },

  chooseFormat(event) {
    if (this.data.exporting) return
    this.setData({ format: event.currentTarget.dataset.format })
  },

  chooseScope(event) {
    if (this.data.exporting) return
    this.setData({ scope: event.currentTarget.dataset.scope })
  },

  /** 创建异步导出任务；后端返回 RUNNING，前端轮询任务详情。 */
  startExport() {
    if (this.data.exporting) return
    this.clearPolling()
    this.setData({ exporting: true, error: '', task: null })
    request('/exports', { method: 'POST', data: { scope: this.data.scope, format: this.data.format } })
      .then(task => {
        this.setData({ task })
        this.startPolling(task.export_id)
        this.loadHistory()
      })
      .catch(err => {
        this.setData({ exporting: false, task: null })
        if (err.status === 401) {
          clearTokens()
          wx.reLaunch({ url: '/pages/login/index' })
          return
        }
        this.setData({ error: err.message || '导出失败' })
        wx.showToast({ title: err.message || '导出失败', icon: 'none' })
      })
  },

  startPolling(exportId) {
    this.clearPolling()
    if (!exportId) {
      this.setData({ exporting: false, task: null, error: '导出任务创建失败' })
      return
    }
    this.pollAttempts = 0
    this.pollTask(exportId)
  },

  pollTask(exportId) {
    if (this.pollAttempts >= 120) {
      this.setData({ exporting: false, task: null, error: '导出耗时过长，请稍后重试' })
      return
    }
    this.pollAttempts += 1
    this.pollTimer = setTimeout(() => {
      request(`/exports/${exportId}`)
        .then(task => {
          if (task.status === 'DONE') {
            this.pollTimer = null
            this.setData({ exporting: false, task })
            wx.showToast({ title: '导出已生成', icon: 'success' })
            this.loadHistory()
            return
          }
          if (task.status === 'FAILED' || task.status === 'EXPIRED' || task.status === 'DELIVERED') {
            this.pollTimer = null
            const message = task.status === 'EXPIRED'
              ? '导出文件已过期，请重新导出'
              : '导出失败，请重新导出'
            this.setData({ exporting: false, task: null, error: message })
            this.loadHistory()
            return
          }
          this.setData({ task })
          this.pollTask(exportId)
        })
        .catch(err => {
          this.pollTimer = null
          this.setData({ exporting: false, task: null })
          if (err.status === 401) {
            clearTokens()
            wx.reLaunch({ url: '/pages/login/index' })
            return
          }
          this.setData({ error: err.message || '导出状态查询失败' })
        })
    }, 1500)
  },

  clearPolling() {
    if (this.pollTimer) {
      clearTimeout(this.pollTimer)
      this.pollTimer = null
    }
    this.pollAttempts = 0
  },

  /** 下载并转发到微信聊天；小程序不能直接打开 JSON/CSV。 */
  download() {
    this.downloadFile(false, this.data.task)
  },

  downloadHistory(event) {
    const exportId = String(event.currentTarget.dataset.id || '')
    const task = (this.data.history || []).find(item => String(item.export_id) === exportId)
    if (!task || task.status !== 'DONE' || !task.download_url) {
      wx.showToast({ title: '该导出文件不可下载', icon: 'none' })
      return
    }
    this.downloadFile(false, task)
  },

  downloadFile(retried, taskToDownload) {
    const task = taskToDownload || this.data.task
    if (!task || this.data.downloading) return
    const tokens = getTokens()
    this.setData({ downloading: true })
    wx.showLoading({ title: '正在下载', mask: true })
    wx.downloadFile({
      url: `${BASE_URL}${task.download_url}`,
      header: tokens && tokens.accessToken ? { Authorization: `Bearer ${tokens.accessToken}` } : {},
      success: res => {
        wx.hideLoading()
        if (res.statusCode === 401 && !retried) {
          refreshTokens()
            .then(() => {
              this.setData({ downloading: false })
              this.downloadFile(true, task)
            })
            .catch(() => {
              this.setData({ downloading: false })
              clearTokens()
              wx.reLaunch({ url: '/pages/login/index' })
            })
          return
        }
        this.setData({ downloading: false })
        if (res.statusCode !== 200) {
          wx.showToast({ title: `下载失败（HTTP ${res.statusCode}）`, icon: 'none' })
          return
        }
        this.shareFile(res.tempFilePath, task)
      },
      fail: err => {
        wx.hideLoading()
        this.setData({ downloading: false })
        wx.showToast({ title: err.errMsg || '下载失败', icon: 'none' })
      },
    })
  },

  shareFile(filePath, task) {
    const extension = task.format === 'CSV' ? 'csv' : 'json'
    const fileName = `offerdesk-export-${task.export_id}.${extension}`
    if (!wx.shareFileMessage) {
      wx.showModal({
        title: '导出完成',
        content: '当前微信版本不支持转发文件，请升级微信后重试。',
        showCancel: false,
      })
      return
    }
    wx.shareFileMessage({
      filePath,
      fileName,
      fail: () => wx.showToast({ title: '文件已下载，转发已取消', icon: 'none' }),
    })
  },

  reset() {
    this.clearPolling()
    this.setData({ exporting: false, task: null, error: '' })
  },

  goBack() {
    const pages = getCurrentPages()
    if (pages.length > 1) {
      wx.navigateBack()
      return
    }
    wx.switchTab({ url: '/pages/me/index' })
  },
})
