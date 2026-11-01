// 岗位定制优化：根据匹配报告缺口生成安全改写建议。
// 建议只改写已有能力条目；接受后从来源版本生成独立新版本，原版本不变。
const { request, getTokens, clearTokens } = require('../../utils/request')
const { getContentTop } = require('../../utils/layout')
const ai = require('../../utils/ai')

function trimLength(text, max) {
  const value = (text || '').trim()
  return value.length <= max ? value : value.slice(0, max)
}

Page({
  data: {
    contentTop: 64,
    reportId: '',
    jobId: '',
    sourceVersionId: '',
    jobTitle: '',
    loading: true,
    error: '',
    optimization: null,
    suggestions: [],
    selectedIds: [],
    gaps: [],
    unknownGaps: [],
    gapsVisible: false,
    gapLoaded: false,
    gapLoading: false,
    gapError: '',
    versionName: '',
    setDefault: true,
    saving: false,
    accepted: null,
  },

  onLoad(options) {
    const title = decodeURIComponent(options.title || '')
    this.setData({
      contentTop: getContentTop(),
      reportId: options.report_id || '',
      jobId: options.job_id || '',
      sourceVersionId: options.source_version_id || '',
      jobTitle: title,
      versionName: trimLength('定制版 · ' + (title || '岗位'), 32),
    })
  },

  onShow() {
    if (!getTokens()) {
      wx.reLaunch({ url: '/pages/login/index' })
      return
    }
    if (!this.data.optimization && !this.data.accepted && !this.data.error) {
      this.generate()
    }
  },

  /** 同步生成建议；AI 不可用时后端自动退回规则建议。 */
  generate() {
    const { jobId, reportId, sourceVersionId } = this.data
    if (!jobId || !sourceVersionId) {
      this.setData({ loading: false, error: '缺少报告或简历版本信息' })
      return Promise.resolve()
    }
    this.setData({ loading: true, error: '' })
    return request('/resume/optimizations', {
      method: 'POST',
      data: {
        job_id: jobId,
        report_id: reportId,
        source_resume_version_id: sourceVersionId,
        engine: 'AUTO',
      },
    })
      .then(data => {
        const suggestions = (data.suggestions || []).map(item => Object.assign({}, item, { selected: true }))
        this.setData({
          loading: false,
          optimization: data,
          suggestions,
          selectedIds: suggestions.map(item => item.id),
        })
        this.loadGapDetails()
      })
      .catch(err => {
        this.setData({ loading: false })
        if (err.status === 401) {
          clearTokens()
          wx.reLaunch({ url: '/pages/login/index' })
          return
        }
        if (ai.isAiConsentError(err)) {
          ai.showAiConsentPrompt()
          return
        }
        this.setData({ error: err.message || '优化建议生成失败' })
      })
  },

  /**
   * 拉取当前报告的具体缺口，供用户逐条对照补充证据。
   * 只展示 PARTIAL / MISSING；UNKNOWN 是软性要求，单独提示人工确认。
   */
  loadGapDetails() {
    if (!this.data.reportId || this.data.gapLoading) {
      return Promise.resolve()
    }
    this.setData({ gapLoading: true, gapLoaded: false, gapError: '' })
    return request(`/reports/${this.data.reportId}`)
      .then(report => {
        const items = (report.items || []).map((item, index) => Object.assign({}, item, {
          _order: index,
        }))
        const rank = { MISSING: 0, PARTIAL: 1 }
        const gaps = items
          .filter(item => item.judgement === 'MISSING' || item.judgement === 'PARTIAL')
          .sort((a, b) => (rank[a.judgement] - rank[b.judgement]) || (a._order - b._order))
          .map(item => ({
            id: item.requirement_id || String(item._order),
            content: item.content || '',
            judgement: item.judgement,
            judgementText: item.judgement === 'MISSING' ? '缺少证据' : '部分覆盖',
            tone: item.judgement === 'MISSING' ? 'red' : 'orange',
            reason: item.reason || '',
            evidenceTitle: item.evidence_title || item.evidenceTitle || '',
          }))
        const unknownGaps = items
          .filter(item => item.judgement === 'UNKNOWN')
          .map(item => ({
            id: item.requirement_id || String(item._order),
            content: item.content || '',
          }))
        this.setData({ gapLoading: false, gapLoaded: true, gaps, unknownGaps })
      })
      .catch(err => {
        this.setData({
          gapLoading: false,
          gapLoaded: false,
          gapError: err.message || '缺口详情加载失败',
        })
      })
  },

  toggleGaps() {
    const next = !this.data.gapsVisible
    this.setData({ gapsVisible: next })
    if (next && !this.data.gapLoaded && !this.data.gapLoading) {
      this.loadGapDetails()
    }
  },

  toggleSuggestion(event) {
    const id = event.currentTarget.dataset.id
    const suggestions = this.data.suggestions.map(item =>
      item.id === id ? Object.assign({}, item, { selected: !item.selected }) : item)
    this.setData({
      suggestions,
      selectedIds: suggestions.filter(item => item.selected).map(item => item.id),
    })
  },

  selectAll() {
    const allSelected = this.data.selectedIds.length === this.data.suggestions.length
    const suggestions = this.data.suggestions.map(item =>
      Object.assign({}, item, { selected: !allSelected }))
    this.setData({
      suggestions,
      selectedIds: allSelected ? [] : suggestions.map(item => item.id),
    })
  },

  onVersionInput(event) {
    this.setData({ versionName: event.detail.value })
  },

  onDefaultChange(event) {
    this.setData({ setDefault: event.detail.value })
  },

  /** 接受选中建议：后端只生成新版本快照，不修改原能力条目。 */
  accept() {
    if (this.data.saving || !this.data.selectedIds.length || !this.data.optimization) return
    const name = (this.data.versionName || '').trim()
    if (!name) {
      wx.showToast({ title: '请填写版本名', icon: 'none' })
      return
    }
    this.setData({ saving: true })
    request(`/resume/optimizations/${this.data.optimization.id}/accept`, {
      method: 'POST',
      data: {
        target_version_name: name,
        selected_suggestion_ids: this.data.selectedIds,
        set_default: this.data.setDefault,
      },
    })
      .then(version => {
        this.setData({ saving: false, accepted: version })
        wx.showToast({ title: '定制版已生成', icon: 'success' })
      })
      .catch(err => {
        this.setData({ saving: false })
        if (err.status === 401) {
          clearTokens()
          wx.reLaunch({ url: '/pages/login/index' })
          return
        }
        wx.showToast({ title: err.message || '生成失败', icon: 'none' })
      })
  },

  /** 用定制版重新生成报告，验证改写后的覆盖度。 */
  goReport() {
    if (!this.data.accepted) return
    request(`/jobs/${this.data.jobId}/match`, {
      method: 'POST',
      data: { resume_version_id: this.data.accepted.id },
    })
      .then(report => {
        wx.redirectTo({ url: `/pages/report/index?id=${report.id}` })
      })
      .catch(err => {
        wx.showToast({ title: err.message || '报告生成失败', icon: 'none' })
      })
  },

  goResume() {
    wx.navigateTo({ url: '/pages/resume/index' })
  },

  goBack() {
    const pages = getCurrentPages()
    if (pages.length > 1) {
      wx.navigateBack()
      return
    }
    wx.navigateTo({ url: `/pages/report/index?id=${this.data.reportId}` })
  },
})
