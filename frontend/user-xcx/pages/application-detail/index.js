// 投递详情：投递信息、状态时间线、面试安排、复盘与撤销投递。
// 可推进状态由后端 allowed_transitions 返回，前端不再维护状态机。
const { request, getTokens, clearTokens } = require('../../utils/request')
const { getContentTop } = require('../../utils/layout')
const { STATUS_TEXT, STATUS_CLASS } = require('../../utils/status')

const ACTIVE_STATUSES = ['APPLIED', 'VIEWED', 'ASSESSMENT', 'TECH1', 'TECH2', 'HR', 'NO_RESPONSE']
const ROUND_TEXT = { TECH1: '一面', TECH2: '二面', HR: 'HR 面', OTHER: '其他' }
const RESULT_TEXT = { PENDING: '待出结果', PASS: '通过', FAIL: '未通过', CANCELLED: '已取消' }
const RESULT_TONE = { PENDING: 'orange', PASS: 'green', FAIL: 'red', CANCELLED: 'neutral' }
const INTERVIEW_ROUNDS = ['一面', '二面', 'HR 面']
const INTERVIEW_ROUND_VALUES = ['TECH1', 'TECH2', 'HR']
const REVIEW_ROUNDS = ['一面', '二面', 'HR 面', '其他']
const REVIEW_ROUND_VALUES = ['TECH1', 'TECH2', 'HR', 'OTHER']
const CHANNEL_TEXT = { BOSS: 'Boss', OFFICIAL: '官网', REFERRAL: '内推', GROUP: '群内', OTHER: '其他' }
const WITHDRAW_REASONS = [
  { label: '岗位不匹配', value: 'MISMATCH' },
  { label: '城市不合适', value: 'LOCATION' },
  { label: '薪资不合适', value: 'SALARY' },
  { label: '岗位已关闭', value: 'CLOSED' },
  { label: '其他', value: 'OTHER' },
]

function pad(value) {
  return value < 10 ? `0${value}` : `${value}`
}

function formatDate(value) {
  const matched = String(value || '').match(/^\d{4}-(\d{2})-(\d{2})/)
  if (!matched) return ''
  return `${Number(matched[1])}-${matched[2]}`
}

function formatApplied(value) {
  const matched = String(value || '').match(/^\d{4}-(\d{2})-(\d{2})/)
  if (!matched) return ''
  return `${matched[1]}-${matched[2]} 投递`
}

function formatDateTime(value) {
  const matched = String(value || '').match(/^\d{4}-(\d{2})-(\d{2})T(\d{2}):(\d{2})/)
  if (!matched) return ''
  return `${matched[1]}-${matched[2]} ${matched[3]}:${matched[4]}`
}

Page({
  data: {
    contentTop: 64,
    id: '',
    detail: null,
    transitions: [],
    terminal: false,
    withdrawable: false,
    canRevert: false,
    interviews: [],
    reviews: [],
    loading: true,
    error: '',
    saving: false,
    // 面试弹层
    interviewVisible: false,
    editingInterviewId: '',
    interviewRounds: INTERVIEW_ROUNDS,
    interviewRoundIndex: 0,
    interviewDate: '',
    interviewTime: '10:00',
    interviewNote: '',
    // 复盘弹层
    reviewVisible: false,
    editingReviewId: '',
    reviewRounds: REVIEW_ROUNDS,
    reviewRoundIndex: 0,
    reviewText: '',
  },

  onLoad(options) {
    this.setData({ contentTop: getContentTop(), id: options.id || '' })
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

  load() {
    const id = this.data.id
    if (!id) {
      this.setData({ loading: false, error: '投递不存在' })
      return Promise.resolve()
    }
    this.setData({ loading: true, error: '' })
    return Promise.all([
      request(`/applications/${id}`),
      request(`/applications/${id}/events`),
    ])
      .then(([data, eventList]) => {
        const application = data.application || {}
        const events = (eventList.items || []).map((event, index, list) => ({
          id: event.id,
          date: formatDate(event.occurred_at),
          title: event.from_status
            ? `${STATUS_TEXT[event.from_status] || event.from_status} → ${STATUS_TEXT[event.to_status] || event.to_status}`
            : `投递 · ${STATUS_TEXT[event.to_status] || event.to_status}`,
          note: event.note || '',
          latest: index === list.length - 1,
        }))
        const latest = events.length ? events[events.length - 1] : null
        this.setData({
          detail: {
            company: application.company || '未命名公司',
            title: application.title || '岗位待解析',
            city: application.city || '',
            channelText: CHANNEL_TEXT[application.application_channel] || '',
            appliedText: formatApplied(application.applied_at),
            statusText: STATUS_TEXT[application.current_status] || application.current_status,
            statusClass: STATUS_CLASS[application.current_status] || 'neutral',
            score: application.match_score === null || application.match_score === undefined
              ? '—'
              : application.match_score,
            versionLabel: application.resume_version_name || '未记录版本',
            resumeName: application.resume_name || '未记录简历',
            resumeDeleted: Boolean(application.resume_deleted),
            version: application.version || 1,
            followups: events.length,
            events,
            note: latest && latest.note ? latest.note : '暂无备注',
          },
          transitions: data.allowed_transitions || [],
          terminal: (data.allowed_transitions || []).length === 0,
          withdrawable: ACTIVE_STATUSES.includes(application.current_status),
          canRevert: data.can_revert === true,
          interviews: this.mapInterviews(data.interviews || []),
          reviews: this.mapReviews(data.reviews || []),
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

  mapInterviews(items) {
    return items.map(item => ({
      id: item.id,
      round: item.round,
      scheduledAt: item.scheduled_at,
      title: `${ROUND_TEXT[item.round] || item.round} · 第 ${item.seq || 1} 场`,
      timeText: item.completed_at
        ? `完成于 ${formatDateTime(item.completed_at)}`
        : `计划 ${formatDateTime(item.scheduled_at)}`,
      resultText: RESULT_TEXT[item.result] || item.result || '待出结果',
      resultTone: RESULT_TONE[item.result] || 'orange',
      completed: Boolean(item.completed_at),
      note: item.note || '',
    }))
  },

  mapReviews(items) {
    return items.map(item => ({
      id: item.id,
      round: item.round,
      title: `${ROUND_TEXT[item.round] || '其他'}复盘`,
      timeText: formatDate(item.created_at),
      text: item.raw_text,
    }))
  },

  /**
   * 可推进状态来自后端；动作确认后再用当前版本号提交，避免覆盖并发修改。
   * 撤销投递走独立接口，需要记录原因，因此从普通推进菜单中排除。
   */
  advanceStatus() {
    const transitions = this.data.transitions.filter(value => value !== 'WITHDRAWN')
    if (!transitions.length) {
      wx.showToast({ title: '当前没有可推进状态', icon: 'none' })
      return
    }
    wx.showActionSheet({
      itemList: transitions.map(value => STATUS_TEXT[value] || value),
      success: res => {
        const toStatus = transitions[res.tapIndex]
        request(`/applications/${this.data.id}/status`, {
          method: 'PATCH',
          data: { to_status: toStatus, version: this.data.detail.version },
        })
          .then(() => {
            wx.showToast({ title: '状态已更新', icon: 'success' })
            this.load()
          })
          .catch(err => {
            if (err.code === 40903) {
              wx.showToast({ title: '状态已变化，正在刷新', icon: 'none' })
              this.load()
              return
            }
            wx.showToast({ title: err.message || '更新失败', icon: 'none' })
          })
      },
    })
  },

  /** 撤销最近一次状态推进：只在 10 分钟内可用，由后端二次校验。 */
  revertStatus() {
    if (!this.data.canRevert || this.data.saving) return
    wx.showModal({
      title: '撤销最近一次状态推进？',
      content: '会追加一条反向事件，原事件不会被删除。',
      confirmText: '撤销',
      success: res => {
        if (!res.confirm) return
        this.setData({ saving: true })
        request(`/applications/${this.data.id}/revert`, {
          method: 'POST',
          data: { version: this.data.detail.version },
        })
          .then(() => {
            this.setData({ saving: false })
            wx.showToast({ title: '已撤销最近一次推进', icon: 'success' })
            this.load()
          })
          .catch(err => {
            this.setData({ saving: false })
            if (err.status === 401) {
              clearTokens()
              wx.reLaunch({ url: '/pages/login/index' })
              return
            }
            wx.showToast({ title: err.message || '撤销失败', icon: 'none' })
          })
      },
    })
  },

  /** 撤销投递：记录原因并取消该投递下所有待办。 */
  withdrawApplication() {
    if (!this.data.withdrawable) return
    wx.showActionSheet({
      itemList: WITHDRAW_REASONS.map(item => item.label),
      success: res => {
        const reason = WITHDRAW_REASONS[res.tapIndex].value
        wx.showModal({
          title: '撤销这次投递？',
          content: '撤销后会取消该投递下所有待办，历史事件仍会保留。',
          confirmText: '撤销',
          confirmColor: '#a83b35',
          success: confirm => {
            if (!confirm.confirm) return
            request(`/applications/${this.data.id}/withdraw`, {
              method: 'POST',
              data: { version: this.data.detail.version, reason },
            })
              .then(() => {
                wx.showToast({ title: '已撤销投递', icon: 'success' })
                this.load()
              })
              .catch(err => {
                if (err.code === 40903) {
                  wx.showToast({ title: '状态已变化，正在刷新', icon: 'none' })
                  this.load()
                  return
                }
                wx.showToast({ title: err.message || '撤销失败', icon: 'none' })
              })
          },
        })
      },
    })
  },

  openInterview() {
    const now = new Date()
    this.setData({
      interviewVisible: true,
      editingInterviewId: '',
      interviewRoundIndex: 0,
      interviewDate: `${now.getFullYear()}-${pad(now.getMonth() + 1)}-${pad(now.getDate())}`,
      interviewTime: '10:00',
      interviewNote: '',
    })
  },

  editInterview(event) {
    const id = String(event.currentTarget.dataset.id || '')
    const item = (this.data.interviews || []).find(value => String(value.id) === id)
    if (!item || !item.scheduledAt) return
    const date = new Date(item.scheduledAt)
    this.setData({
      interviewVisible: true,
      editingInterviewId: id,
      interviewRoundIndex: Math.max(0, INTERVIEW_ROUND_VALUES.indexOf(item.round)),
      interviewDate: `${date.getFullYear()}-${pad(date.getMonth() + 1)}-${pad(date.getDate())}`,
      interviewTime: `${pad(date.getHours())}:${pad(date.getMinutes())}`,
      interviewNote: item.note || '',
    })
  },

  deleteInterview(event) {
    const id = String(event.currentTarget.dataset.id || '')
    if (!id) return
    wx.showModal({
      title: '删除面试',
      content: '会同时取消这场面试生成的感谢/复盘待办，确认删除？',
      confirmText: '删除',
      confirmColor: '#c0392b',
      success: res => {
        if (!res.confirm) return
        request(`/interviews/${id}`, { method: 'DELETE' })
          .then(() => {
            wx.showToast({ title: '面试已删除', icon: 'success' })
            this.load()
          })
          .catch(err => wx.showToast({ title: err.message || '删除失败', icon: 'none' }))
      },
    })
  },

  closeInterview() {
    if (this.data.saving) return
    this.setData({ interviewVisible: false })
  },

  onInterviewRound(event) {
    this.setData({ interviewRoundIndex: Number(event.detail.value) })
  },

  onInterviewDate(event) {
    this.setData({ interviewDate: event.detail.value })
  },

  onInterviewTime(event) {
    this.setData({ interviewTime: event.detail.value })
  },

  onInterviewNote(event) {
    this.setData({ interviewNote: event.detail.value })
  },

  saveInterview() {
    if (this.data.saving) return
    if (!this.data.interviewDate) {
      wx.showToast({ title: '请选择面试日期', icon: 'none' })
      return
    }
    this.setData({ saving: true })
    const editingId = this.data.editingInterviewId
    const payload = {
      scheduled_at: `${this.data.interviewDate}T${this.data.interviewTime}:00+08:00`,
      note: this.data.interviewNote,
    }
    if (!editingId) {
      payload.round = INTERVIEW_ROUND_VALUES[this.data.interviewRoundIndex]
    }
    request(editingId ? `/interviews/${editingId}` : `/applications/${this.data.id}/interviews`, {
      method: editingId ? 'PATCH' : 'POST',
      data: payload,
    })
      .then(() => {
        this.setData({ saving: false, interviewVisible: false, editingInterviewId: '' })
        wx.showToast({ title: editingId ? '面试已更新' : '面试已记录', icon: 'success' })
        this.load()
      })
      .catch(err => {
        this.setData({ saving: false })
        wx.showToast({ title: err.message || '保存失败', icon: 'none' })
      })
  },

  /** 标记面试完成，会生成感谢信和复盘任务。 */
  completeInterview(event) {
    const id = event.currentTarget.dataset.id
    wx.showActionSheet({
      itemList: ['通过', '未通过'],
      success: res => {
        const result = res.tapIndex === 0 ? 'PASS' : 'FAIL'
        request(`/interviews/${id}`, {
          method: 'PATCH',
          data: { completed_at: new Date().toISOString(), result },
        })
          .then(() => {
            wx.showToast({ title: '已标记完成', icon: 'success' })
            this.load()
          })
          .catch(err => wx.showToast({ title: err.message || '更新失败', icon: 'none' }))
      },
    })
  },

  openReview() {
    this.setData({
      reviewVisible: true,
      editingReviewId: '',
      reviewRoundIndex: 0,
      reviewText: '',
    })
  },

  editReview(event) {
    const id = String(event.currentTarget.dataset.id || '')
    const item = (this.data.reviews || []).find(value => String(value.id) === id)
    if (!item) return
    this.setData({
      reviewVisible: true,
      editingReviewId: id,
      reviewRoundIndex: Math.max(0, REVIEW_ROUND_VALUES.indexOf(item.round)),
      reviewText: item.text || '',
    })
  },

  deleteReview(event) {
    const id = String(event.currentTarget.dataset.id || '')
    if (!id) return
    wx.showModal({
      title: '删除复盘',
      content: '确认删除这条复盘记录？',
      confirmText: '删除',
      confirmColor: '#c0392b',
      success: res => {
        if (!res.confirm) return
        request(`/reviews/${id}`, { method: 'DELETE' })
          .then(() => {
            wx.showToast({ title: '复盘已删除', icon: 'success' })
            this.load()
          })
          .catch(err => wx.showToast({ title: err.message || '删除失败', icon: 'none' }))
      },
    })
  },

  closeReview() {
    if (this.data.saving) return
    this.setData({ reviewVisible: false })
  },

  onReviewRound(event) {
    this.setData({ reviewRoundIndex: Number(event.detail.value) })
  },

  onReviewText(event) {
    this.setData({ reviewText: event.detail.value })
  },

  saveReview() {
    const text = (this.data.reviewText || '').trim()
    if (!text) {
      wx.showToast({ title: '请先写一点复盘', icon: 'none' })
      return
    }
    if (this.data.saving) return
    this.setData({ saving: true })
    const editingId = this.data.editingReviewId
    request(editingId ? `/reviews/${editingId}` : `/applications/${this.data.id}/reviews`, {
      method: editingId ? 'PATCH' : 'POST',
      data: {
        round: REVIEW_ROUND_VALUES[this.data.reviewRoundIndex],
        raw_text: text,
      },
    })
      .then(() => {
        this.setData({ saving: false, reviewVisible: false, editingReviewId: '' })
        wx.showToast({ title: editingId ? '复盘已更新' : '复盘已保存', icon: 'success' })
        this.load()
      })
      .catch(err => {
        this.setData({ saving: false })
        wx.showToast({ title: err.message || '保存失败', icon: 'none' })
      })
  },

  goBack() {
    const pages = getCurrentPages()
    if (pages.length > 1) {
      wx.navigateBack()
      return
    }
    wx.switchTab({ url: '/pages/applications/index' })
  },
})
