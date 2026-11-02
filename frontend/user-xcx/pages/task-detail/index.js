// 跟进任务详情：建议话术、结果记录、备注与完成/跳过。
// 任务完成通过 PATCH /tasks/{id} 回写，result/note 由后端保存。
const { request, getTokens, clearTokens } = require('../../utils/request')
const { getContentTop } = require('../../utils/layout')
const { TASK_TYPES, formatPlanAt, localDateKey } = require('../../utils/task')

const RESULT_OPTIONS = [
  { key: 'REPLIED', label: '已回复' },
  { key: 'NO_REPLY', label: '未回复' },
  { key: 'INTERVIEW', label: '已约面' },
  { key: 'REJECTED', label: '被拒' },
]

const FOLLOW_UP_TYPES = ['SILENT_7D', 'NO_RESPONSE']
const RESULT_LABELS = {
  REPLIED: '已回复',
  NO_REPLY: '未回复',
  INTERVIEW: '已约面',
  REJECTED: '被拒',
  UNKNOWN: '未确认',
}

function decode(value) {
  try {
    return decodeURIComponent(value || '')
  } catch (e) {
    return value || ''
  }
}

function messageVariants(type, company) {
  const target = company || '贵公司'
  if (type === 'THANKS') {
    return [
      `您好，感谢您今天的时间。和您聊完，对${target}的团队和业务有了更具体的了解，也更期待有机会加入。后续如果需要我补充任何材料，随时联系我。谢谢！`,
      `您好，感谢今天的面试机会。今天的交流让我对岗位职责有了更清晰的认识，也更确定自己愿意加入${target}。如有需要补充的材料，请随时告诉我。`,
      `您好，感谢今天的时间，收获很多。期待后续消息，也欢迎随时联系我补充材料。谢谢！`,
    ]
  }
  return [
    `您好，我是之前投递${target}的候选人。想确认一下简历是否已经收到、流程大概什么时候推进？如果方便，我可以补充一份与岗位相关的项目说明。谢谢！`,
    `您好，打扰一下。想跟进一下${target}这个岗位的进度，目前还需要我补充什么材料吗？感谢！`,
    `您好，想确认一下${target}岗位的简历进度，谢谢！`,
  ]
}

function buildHeader(type, company, dueText, planAt) {
  const meta = TASK_TYPES[type] || { label: '跟进任务' }
  const base = {
    kicker: `FOLLOW UP · ${dueText}`,
    headline: '问一句，不丢人',
    completeText: '完成这次跟进',
    showMessage: true,
    showResult: true,
    showReviewLink: false,
    showDeadlineLink: false,
    notePlaceholder: 'HR 说这周会安排笔试……',
    sub: `${company} · ${meta.label}${planAt ? ' · 计划 ' + planAt : ''}`,
  }

  if (type === 'THANKS') {
    return Object.assign(base, {
      kicker: `THANK YOU · ${dueText}`,
      headline: '把感谢说具体',
      completeText: '完成感谢信',
      showResult: false,
      notePlaceholder: '记一下面试官提到的重点，或者需要补充的材料。',
    })
  }
  if (type === 'REVIEW') {
    return Object.assign(base, {
      kicker: `REVIEW · ${dueText}`,
      headline: '趁记得，写下来',
      completeText: '完成复盘',
      showMessage: false,
      showResult: false,
      showReviewLink: true,
      notePlaceholder: '这次面试问了什么？哪里答得不好？下次怎么改？',
    })
  }
  if (type === 'DEADLINE') {
    return Object.assign(base, {
      kicker: `DEADLINE · ${dueText}`,
      headline: '先投出去，再说',
      completeText: '去记录投递',
      showMessage: false,
      showResult: false,
      showDeadlineLink: true,
      notePlaceholder: '投递时用了哪个渠道？有什么要记的？',
    })
  }
  if (!FOLLOW_UP_TYPES.includes(type)) {
    return Object.assign(base, {
      showMessage: false,
      showResult: false,
    })
  }
  return base
}

Page({
  data: {
    contentTop: 64,
    id: '',
    type: '',
    company: '',
    applicationId: '',
    jobId: '',
    kicker: '',
    headline: '',
    sub: '',
    completeText: '完成任务',
    showMessage: false,
    showResult: false,
    showReviewLink: false,
    showDeadlineLink: false,
    notePlaceholder: '',
    messageVariants: [],
    messageIndex: 0,
    message: '',
    resultOptions: RESULT_OPTIONS,
    selectedResult: '',
    note: '',
    saving: false,
    loading: true,
    readOnly: false,
    status: '',
    statusText: '',
    resultText: '',
    doneText: '',
    savedNote: '',
  },

  onLoad(options) {
    const id = decode(options.id)
    const type = decode(options.type)
    const company = decode(options.company)
    const applicationId = decode(options.application_id)
    const jobId = decode(options.job_id)
    const overdueDays = Number(decode(options.overdue_days)) || 0
    const rawPlanAt = decode(options.plan_at)
    const planText = formatPlanAt(rawPlanAt)
    const planDate = String(rawPlanAt).slice(0, 10)
    const todayKey = localDateKey(new Date())
    const dueText = overdueDays > 0
      ? `逾期 ${overdueDays} 天`
      : planDate === todayKey
        ? '今天到期'
        : '未到期'
    const header = buildHeader(type, company, dueText, planText)
    const variants = messageVariants(type, company)

    this.setData({
      contentTop: getContentTop(),
      id,
      type,
      company,
      applicationId,
      jobId,
      kicker: header.kicker,
      headline: header.headline,
      sub: header.sub,
      completeText: header.completeText,
      showMessage: header.showMessage,
      showResult: header.showResult,
      showReviewLink: header.showReviewLink,
      showDeadlineLink: header.showDeadlineLink,
      notePlaceholder: header.notePlaceholder,
      messageVariants: variants,
      message: variants[0] || '',
    })
    this.loadTask()
  },

  onShow() {
    if (!getTokens()) {
      wx.reLaunch({ url: '/pages/login/index' })
    }
  },

  /** 拉取任务详情，完成态切换为只读，展示结果、备注和完成时间。 */
  loadTask() {
    if (!this.data.id) {
      this.setData({ loading: false })
      return Promise.resolve()
    }
    return request(`/tasks/${this.data.id}`)
      .then(task => {
        const status = task.status || ''
        const readOnly = status !== 'PENDING'
        const doneText = task.done_at ? formatPlanAt(task.done_at) : ''
        const meta = TASK_TYPES[task.type] || { label: '跟进任务' }
        const statusText = status === 'DONE' ? '已完成'
          : status === 'SKIPPED' ? '已跳过'
            : status === 'CANCELED' ? '已取消' : '待处理'
        const resultText = RESULT_LABELS[task.result] || task.result || '未填写'
        const canMessage = ['THANKS', 'SILENT_7D', 'NO_RESPONSE'].includes(task.type)
        const savedMessage = String(task.suggested_message || '').trim()
        const variants = canMessage
          ? (savedMessage ? [savedMessage] : messageVariants(task.type, task.company || this.data.company))
          : []
        const next = {
          loading: false,
          status,
          statusText,
          readOnly,
          doneText,
          resultText,
          savedNote: task.note || '',
          showMessage: canMessage && variants.length > 0,
          messageVariants: variants,
          message: variants[0] || '',
          messageIndex: 0,
        }
        if (readOnly) {
          Object.assign(next, {
            kicker: status === 'SKIPPED' ? 'TASK SKIPPED · 已跳过' : 'TASK DONE · 已完成',
            headline: status === 'SKIPPED' ? '这次任务已跳过' : '这次任务已完成',
            sub: `${task.company || this.data.company || '岗位待办'} · ${meta.label}${doneText ? ' · 完成于 ' + doneText : ''}`,
            showResult: false,
            showReviewLink: false,
            showDeadlineLink: false,
          })
        }
        this.setData(next)
      })
      .catch(err => {
        this.setData({ loading: false })
        if (err.status === 401) {
          clearTokens()
          wx.reLaunch({ url: '/pages/login/index' })
          return
        }
        wx.showToast({ title: err.message || '任务详情加载失败', icon: 'none' })
      })
  },

  copyMessage() {
    if (!this.data.message) return
    wx.setClipboardData({
      data: this.data.message,
      success: () => wx.showToast({ title: '话术已复制', icon: 'success' }),
    })
  },

  nextMessage() {
    const variants = this.data.messageVariants
    if (variants.length < 2) return
    const next = (this.data.messageIndex + 1) % variants.length
    this.setData({ messageIndex: next, message: variants[next] })
  },

  selectResult(event) {
    const key = event.currentTarget.dataset.key
    this.setData({ selectedResult: this.data.selectedResult === key ? '' : key })
  },

  onNoteInput(event) {
    this.setData({ note: event.detail.value })
  },

  complete() {
    if (this.data.readOnly || this.data.saving || !this.data.id) return
    // 截止提醒必须先记录投递；记录投递后后端会自动完成该提醒。
    if (this.data.type === 'DEADLINE') {
      this.goJob()
      return
    }
    this.setData({ saving: true })
    const payload = { action: 'DONE' }
    if (this.data.selectedResult) payload.result = this.data.selectedResult
    const note = (this.data.note || '').trim()
    if (note) payload.note = note
    if (this.data.showMessage && this.data.message) payload.message = this.data.message

    request(`/tasks/${this.data.id}`, { method: 'PATCH', data: payload })
      .then(() => {
        this.setData({ saving: false })
        wx.showToast({ title: '已记录这次跟进', icon: 'success' })
        setTimeout(() => this.goBack(), 400)
      })
      .catch(err => {
        this.setData({ saving: false })
        if (err.status === 401) {
          clearTokens()
          wx.reLaunch({ url: '/pages/login/index' })
          return
        }
        wx.showToast({ title: err.message || '提交失败', icon: 'none' })
      })
  },

  skip() {
    if (this.data.readOnly || this.data.saving || !this.data.id) return
    this.setData({ saving: true })
    request(`/tasks/${this.data.id}`, { method: 'PATCH', data: { action: 'SKIP' } })
      .then(() => {
        this.setData({ saving: false })
        wx.showToast({ title: '已跳过', icon: 'success' })
        setTimeout(() => this.goBack(), 400)
      })
      .catch(err => {
        this.setData({ saving: false })
        wx.showToast({ title: err.message || '操作失败', icon: 'none' })
      })
  },

  snooze() {
    if (this.data.readOnly || this.data.saving || !this.data.id) return
    const until = new Date(Date.now() + 24 * 60 * 60 * 1000).toISOString()
    this.setData({ saving: true })
    request(`/tasks/${this.data.id}/snooze`, { method: 'POST', data: { until } })
      .then(() => {
        this.setData({ saving: false })
        wx.showToast({ title: '已顺延一天', icon: 'success' })
        setTimeout(() => this.goBack(), 400)
      })
      .catch(err => {
        this.setData({ saving: false })
        wx.showToast({ title: err.message || '顺延失败', icon: 'none' })
      })
  },

  goReview() {
    if (!this.data.applicationId) {
      wx.showToast({ title: '这条任务没有关联投递', icon: 'none' })
      return
    }
    wx.navigateTo({ url: `/pages/application-detail/index?id=${this.data.applicationId}` })
  },

  goJob() {
    if (!this.data.jobId) {
      wx.showToast({ title: '这条任务没有关联岗位', icon: 'none' })
      return
    }
    wx.navigateTo({ url: `/pages/job-detail/index?id=${this.data.jobId}` })
  },

  goBack() {
    const pages = getCurrentPages()
    if (pages.length > 1) {
      wx.navigateBack()
      return
    }
    wx.switchTab({ url: '/pages/today/index' })
  },

  noop() {},
})

