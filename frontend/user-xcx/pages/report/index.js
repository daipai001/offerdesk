// 匹配报告：展示总分、覆盖度、门槛与偏好、逐项证据、缺口和 AI 解读。
// 报告由 POST /jobs/{id}/match 生成，读取时使用不可变的 GET /reports/{id}。
// AI 解读只调用 /reports/{id}/ai-analysis，不重新生成报告，也不改变分数。
const { request, getTokens, clearTokens } = require('../../utils/request')
const { getContentTop } = require('../../utils/layout')
const { track } = require('../../utils/track')
const ai = require('../../utils/ai')

const JUDGEMENT_TEXT = { MET: '覆盖', PARTIAL: '部分覆盖', MISSING: '缺失', UNKNOWN: '待确认' }
const JUDGEMENT_TONE = { MET: 'green', PARTIAL: 'orange', MISSING: 'red', UNKNOWN: 'neutral' }
const GATE_TEXT = { MET: '满足', NEAR: '接近', FAIL: '不满足' }
const GATE_TONE = { MET: 'green', NEAR: 'orange', FAIL: 'red' }
const CHANNELS = ['BOSS', 'OFFICIAL', 'REFERRAL', 'GROUP', 'OTHER']
const CHANNEL_LABELS = ['BOSS 直聘', '公司官网', '内推', '求职群', '其他']
const ABANDON_REASONS = [
  { label: '岗位不匹配', value: 'MISMATCH' },
  { label: '城市不合适', value: 'LOCATION' },
  { label: '薪资不合适', value: 'SALARY' },
  { label: '岗位已关闭', value: 'CLOSED' },
  { label: '其他', value: 'OTHER' },
]

function percent(value) {
  return Math.round((Number(value) || 0) * 100)
}

function scoreTone(score) {
  if (score >= 80) return 'green'
  if (score >= 60) return 'orange'
  return 'red'
}

Page({
  data: {
    contentTop: 64,
    id: '',
    loading: true,
    error: '',
    applying: false,
    job: {},
    report: null,
    score: 0,
    rawScore: 0,
    coveragePercent: 0,
    gatePercent: 0,
    capText: '',
    tone: 'neutral',
    gateItems: [],
    items: [],
    scoreNotes: [],
    showProfileAction: false,
    tailoredResume: false,
    hasSoftRequirement: false,
    updatingJudgementId: '',
    gaps: [],
    applicationId: '',
    aiAnalysis: null,
    aiStrengths: [],
    aiRisks: [],
    aiActions: [],
    aiLoading: false,
  },

  onLoad(options) {
    this.setData({
      contentTop: getContentTop(),
      id: options.id || '',
      entrySource: options.source || '',
      entryDirection: options.direction || '',
    })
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

  /** 报告和岗位详情并行读取，岗位信息只用于展示标题和决策入口。 */
  load() {
    const id = this.data.id
    if (!id) {
      this.setData({ loading: false, error: '报告不存在' })
      return Promise.resolve()
    }
    this.setData({ loading: true, error: '' })
    return request(`/reports/${id}`)
      .then(report => request(`/jobs/${report.job_id}`).then(job => ({ report, job })))
      .then(({ report, job }) => {
        this.applyReport(report, job)
        // AI 解读是增强内容，读取失败不阻断报告展示。
        this.loadAiAnalysis(report.id)
      })
      .catch(err => {
        this.setData({ loading: false })
        if (err.status === 401) {
          clearTokens()
          wx.reLaunch({ url: '/pages/login/index' })
          return
        }
        this.setData({ error: err.message || '报告加载失败' })
      })
  },

  applyReport(report, job) {
    const coveragePercent = percent(report.coverage && report.coverage.ratio)
    const gatePercent = percent(report.gate && report.gate.score)
    const capScore = report.cap_score
    let capText = '无封顶'
    if (capScore) {
      capText = report.cap_reason === 'GATE_FAIL'
        ? `硬门槛不满足 · 总分最高 ${capScore}`
        : `硬门槛接近 · 总分最高 ${capScore}`
    }

    const gateItems = (report.gate && report.gate.items ? report.gate.items : []).map(item => Object.assign({}, item, {
      judgementText: GATE_TEXT[item.judgement] || item.judgement,
      judgementTone: GATE_TONE[item.judgement] || 'neutral',
    }))

    const items = (report.items || []).map(item => {
      const soft = !!item.soft
      return Object.assign({}, item, {
        soft,
        manual: !!item.manual,
        weightText: soft ? '软性' : (Number(item.weight) === 3 ? '必须' : '加分'),
        judgementText: JUDGEMENT_TEXT[item.judgement] || item.judgement,
        judgementTone: JUDGEMENT_TONE[item.judgement] || 'neutral',
        evidenceText: item.evidence_title ? `证据：${item.evidence_title}` : '',
      })
    })

    const unknownCount = items.filter(item => item.judgement === 'UNKNOWN').length
    const manualCount = items.filter(item => item.manual).length
    const unfinishedGates = gateItems.filter(item => item.judgement !== 'MET')
    const tailoredResume = /定制/.test(report.resume_version_name || '')
    const scoreNotes = []
    if (capScore && unfinishedGates.length) {
      const types = unfinishedGates
        .map(item => `${item.type}（${item.judgementText}）`)
        .join('、')
      scoreNotes.push(`硬门槛「${types}」尚未完全满足，当前总分最高 ${capScore} 分。`)
    }
    if (unknownCount) {
      scoreNotes.push(`还有 ${unknownCount} 条软性要求无法从简历文本自动验证，按「待确认」计；这类要求已按较低权重计入，分数主要看可验证的技术证据。`)
    }
    if (manualCount) {
      scoreNotes.push(`其中 ${manualCount} 条为人工自述，未经过简历证据校验。`)
    }
    if (tailoredResume) {
      scoreNotes.push('AI 定制只调整已有证据的措辞，不会新增经历或技能；覆盖度没变时，分数不会因为措辞变化而提高。')
    }

    this.setData({
      loading: false,
      error: '',
      report,
      job,
      score: Number(report.score) || 0,
      rawScore: Number(report.raw_score) || 0,
      coveragePercent,
      gatePercent,
      capText,
      tone: scoreTone(Number(report.score) || 0),
      gateItems,
      items,
      gaps: report.gaps || [],
      scoreNotes,
      showProfileAction: unfinishedGates.length > 0,
      tailoredResume,
      hasSoftRequirement: items.some(item => item.soft),
      applicationId: job.application_id || '',
    })
  },

  /** 读取已生成的 AI 解读；未生成时后端返回 null。 */
  loadAiAnalysis(reportId) {
    return request(`/reports/${reportId}/ai-analysis`)
      .then(data => this.applyAiAnalysis(data))
      .catch(() => {})
  },

  applyAiAnalysis(data) {
    if (!data) {
      this.setData({
        aiAnalysis: null,
        aiStrengths: [],
        aiRisks: [],
        aiActions: [],
        aiLoading: false,
      })
      return
    }
    this.setData({
      aiAnalysis: data,
      aiStrengths: data.strengths || [],
      aiRisks: data.risks || [],
      aiActions: data.actions || [],
      aiLoading: false,
    })
  },

  /** 生成 AI 解读：只调用分析接口，不会重新生成报告或改变分数。 */
  generateAiAnalysis() {
    if (this.data.aiLoading || !this.data.report) return
    this.setData({ aiLoading: true })
    request(`/reports/${this.data.report.id}/ai-analysis`, { method: 'POST' })
      .then(data => {
        this.applyAiAnalysis(data)
        wx.showToast({ title: 'AI 分析已生成', icon: 'success' })
      })
      .catch(err => {
        this.setData({ aiLoading: false })
        if (err.status === 401) {
          clearTokens()
          wx.reLaunch({ url: '/pages/login/index' })
          return
        }
        if (ai.isAiConsentError(err)) {
          ai.showAiConsentPrompt()
          return
        }
        wx.showToast({ title: err.message || 'AI 分析失败', icon: 'none' })
      })
  },

  /** 点要求右上角状态，人工修正判定；后端会立即重算覆盖度和分数。 */
  editJudgement(event) {
    if (this.data.updatingJudgementId) return
    const id = String(event.currentTarget.dataset.id || '')
    const item = this.data.items.find(row => String(row.requirement_id) === id)
    if (!id || !item) return
    const choices = [
      { label: '我具备，记为覆盖', value: 'MET' },
      { label: '部分具备，记为部分覆盖', value: 'PARTIAL' },
      { label: '我不具备，记为缺失', value: 'MISSING' },
      { label: '保持待确认', value: 'UNKNOWN' },
    ].filter(choice => choice.value !== item.judgement)
    wx.showActionSheet({
      itemList: choices.map(choice => choice.label),
      success: res => {
        const choice = choices[res.tapIndex]
        if (choice) this.submitJudgement(id, choice.value)
      },
    })
  },

  submitJudgement(requirementId, judgement) {
    if (this.data.updatingJudgementId || !this.data.report) return
    const previousScore = Number(this.data.score) || 0
    this.setData({ updatingJudgementId: String(requirementId) })
    request(`/reports/${this.data.report.id}/items/${requirementId}`, {
      method: 'PATCH',
      data: { judgement },
    })
      .then(report => {
        this.applyReport(report, this.data.job)
        // 人工改判后旧 AI 解读可能已经过时，清空让用户按需重新生成。
        this.applyAiAnalysis(null)
        this.setData({ updatingJudgementId: '' })
        const nextScore = Number(report.score) || 0
        wx.showToast({
          title: nextScore === previousScore
            ? '判定已更新，当前分数受门槛封顶'
            : `分数已更新 ${previousScore} → ${nextScore}`,
          icon: nextScore === previousScore ? 'none' : 'success',
        })
      })
      .catch(err => {
        this.setData({ updatingJudgementId: '' })
        if (err.status === 401) {
          clearTokens()
          wx.reLaunch({ url: '/pages/login/index' })
          return
        }
        wx.showToast({ title: err.message || '更新失败', icon: 'none' })
      })
  },

  /** 进入岗位定制：带上报告、岗位和来源版本，优化页据此生成改写建议。 */
  goOptimize() {
    const report = this.data.report || {}
    if (!report.id || !report.resume_version_id) {
      wx.showToast({ title: '这份报告缺少简历版本信息', icon: 'none' })
      return
    }
    if (this.data.entrySource === 'JOB_PICKER' || this.data.entrySource === 'CAREER') {
      track('OPTIMIZE_START', {
        jobId: report.job_id,
        directionCode: this.data.entryDirection,
        source: this.data.entrySource,
      })
    }
    const title = encodeURIComponent((this.data.job && this.data.job.title) || '')
    wx.navigateTo({
      url: `/pages/resume-optimize/index?report_id=${report.id}&job_id=${report.job_id}`
        + `&source_version_id=${report.resume_version_id}&title=${title}`,
    })
  },

  /** 报告页直接投递：分数和简历版本由后端从 report_id 复制。 */
  goApply() {
    if (this.data.applying) return
    if (this.data.applicationId) {
      wx.navigateTo({ url: `/pages/application-detail/index?id=${this.data.applicationId}` })
      return
    }
    wx.showActionSheet({
      itemList: CHANNEL_LABELS,
      success: res => {
        this.setData({ applying: true })
        const report = this.data.report || {}
        request('/applications', {
          method: 'POST',
          data: {
            job_id: report.job_id,
            report_id: report.id,
            resume_version_id: report.resume_version_id,
            application_channel: CHANNELS[res.tapIndex],
          },
        })
          .then(application => {
            this.setData({ applying: false })
            if (this.data.entrySource === 'JOB_PICKER' || this.data.entrySource === 'CAREER') {
              track('APPLICATION_CREATE', {
                jobId: report.job_id,
                directionCode: this.data.entryDirection,
                source: this.data.entrySource,
              })
            }
            wx.showToast({ title: '已记录投递', icon: 'success' })
            wx.navigateTo({ url: `/pages/application-detail/index?id=${application.id}` })
          })
          .catch(err => {
            this.setData({ applying: false })
            if (err.status === 401) {
              clearTokens()
              wx.reLaunch({ url: '/pages/login/index' })
              return
            }
            wx.showToast({
              title: err.code === 40902 ? '该岗位已有投递' : err.message || '记录失败',
              icon: 'none',
            })
          })
      },
    })
  },

  /** 暂存岗位：统一走岗位决策接口，避免和岗位详情页使用不同的旧接口。 */
  stashJob() {
    if (this.data.applying) return
    const job = this.data.job || {}
    if (job.decision === 'STASHED') {
      wx.showToast({ title: '这个岗位已经在暂存岗', icon: 'none' })
      return
    }
    wx.showModal({
      title: '暂存这个岗位？',
      content: this.data.applicationId
        ? '会撤回进行中的投递，历史事件仍会保留。'
        : '会回到暂存岗，不创建投递记录。',
      confirmText: '暂存',
      success: res => {
        if (res.confirm) this.changeJobDecision('STASHED')
      },
    })
  },

  /** 放弃岗位：有进行中的投递时后端会一并撤销。 */
  abandonJob() {
    if (this.data.applying) return
    wx.showActionSheet({
      itemList: ABANDON_REASONS.map(item => item.label),
      success: res => {
        const reason = ABANDON_REASONS[res.tapIndex].value
        wx.showModal({
          title: '放弃这个岗位？',
          content: this.data.applicationId
            ? '会同时撤销当前进行中的投递，并取消相关待办；历史记录仍会保留。'
            : '放弃后归档到放弃岗，历史记录仍会保留。',
          confirmText: '放弃',
          confirmColor: '#a83b35',
          success: confirm => {
            if (confirm.confirm) this.changeJobDecision('ABANDONED', reason)
          },
        })
      },
    })
  },

  changeJobDecision(decision, reason) {
    const job = this.data.job || {}
    if (!job.id || this.data.applying) return
    this.setData({ applying: true })
    const payload = { decision, note: '报告页调整岗位状态' }
    if (reason) payload.reason = reason
    request(`/jobs/${job.id}/decision`, { method: 'PATCH', data: payload })
      .then(() => {
        this.setData({ applying: false })
        wx.showToast({ title: decision === 'ABANDONED' ? '已放弃' : '已暂存', icon: 'success' })
        setTimeout(() => wx.navigateBack(), 500)
      })
      .catch(err => this.handleDecisionError(err))
  },

  handleDecisionError(err) {
    this.setData({ applying: false })
    if (err.status === 401) {
      clearTokens()
      wx.reLaunch({ url: '/pages/login/index' })
      return
    }
    wx.showToast({ title: err.message || '操作失败', icon: 'none' })
  },

  goProfile() {
    wx.navigateTo({ url: '/pages/profile/index' })
  },

  goBack() {
    const pages = getCurrentPages()
    if (pages.length > 1) {
      wx.navigateBack()
      return
    }
    wx.navigateTo({ url: `/pages/job-detail/index?id=${this.data.report ? this.data.report.job_id : ''}` })
  },
})
