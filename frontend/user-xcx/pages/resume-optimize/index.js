// 岗位定制优化：根据匹配报告缺口生成安全改写建议。
// 建议只改写已有能力条目；接受后从来源版本生成独立新版本，原版本不变。
const { request, getTokens, clearTokens } = require('../../utils/request')
const { getContentTop } = require('../../utils/layout')
const ai = require('../../utils/ai')

function trimLength(text, max) {
  const value = (text || '').trim()
  return value.length <= max ? value : value.slice(0, max)
}

function isVersionLimitError(err) {
  const message = (err && err.message) || ''
  return !!err && err.code === 40001 && message.indexOf('版本') >= 0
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
    versionSheetVisible: false,
    versions: [],
    versionLoading: false,
    versionError: '',
    versionDeletingId: '',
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

  /** 接受选中建议：默认创建新版本；传入 overwriteVersionId 时覆盖当前版本。 */
  accept() {
    this.submitAccept('')
  },

  submitAccept(overwriteVersionId) {
    if (this.data.saving || !this.data.selectedIds.length || !this.data.optimization) return
    const overwriteId = String(overwriteVersionId || '')
    const overwriteVersion = overwriteId
      ? this.data.versions.find(item => item.id === overwriteId) : null
    const name = (this.data.versionName || '').trim()
    if (!overwriteId && !name) {
      wx.showToast({ title: '请填写版本名', icon: 'none' })
      return
    }
    const payload = {
      target_version_name: overwriteVersion ? overwriteVersion.name : name,
      selected_suggestion_ids: this.data.selectedIds,
      set_default: overwriteVersion ? false : this.data.setDefault,
    }
    if (overwriteVersion) payload.overwrite_version_id = overwriteId

    this.setData({ saving: true })
    request(`/resume/optimizations/${this.data.optimization.id}/accept`, {
      method: 'POST',
      data: payload,
    })
      .then(version => {
        const accepted = Object.assign({}, version, { overwritten: !!overwriteVersion })
        this.setData({
          saving: false,
          accepted,
          versionSheetVisible: false,
        })
        wx.showToast({
          title: overwriteVersion ? '当前版本已覆盖' : '定制版已生成',
          icon: 'success',
        })
      })
      .catch(err => {
        this.setData({ saving: false })
        if (err.status === 401) {
          clearTokens()
          wx.reLaunch({ url: '/pages/login/index' })
          return
        }
        if (isVersionLimitError(err)) {
          this.openVersionLimitSheet()
          return
        }
        wx.showToast({ title: err.message || '生成失败', icon: 'none' })
      })
  },

  /** 版本已满 3 个：让用户直接选一个历史版本归档，再自动重试生成。 */
  openVersionLimitSheet() {
    this.setData({ versionSheetVisible: true, versionLoading: true, versionError: '' })
    return request('/resume')
      .then(data => {
        const versions = (data.versions || []).map(item => ({
          id: String(item.id),
          name: item.name || '未命名版本',
          itemCount: Number(item.item_count) || 0,
          isDefault: !!item.is_default,
          isSource: String(item.id) === String(this.data.sourceVersionId || ''),
          createdText: String(item.created_at || '').slice(0, 10) || '时间未知',
        }))
        this.setData({ versionLoading: false, versions })
      })
      .catch(err => {
        this.setData({ versionLoading: false, versionError: err.message || '版本列表加载失败' })
      })
  },

  closeVersionLimitSheet() {
    if (this.data.versionDeletingId) return
    this.setData({ versionSheetVisible: false })
  },

  /** 先查看版本内容再决定删哪一个；预览页是只读的，不会改动当前版本。 */
  previewVersion(event) {
    if (this.data.versionDeletingId) return
    const id = String(event.currentTarget.dataset.id || '')
    if (!id) return
    wx.navigateTo({ url: `/pages/version-detail/index?id=${id}&mode=preview` })
  },

  /** 版本已满但不想删历史版本时，用本次改写覆盖当前版本。 */
  overwriteCurrentVersion(event) {
    if (this.data.saving || this.data.versionDeletingId) return
    const id = String(event.currentTarget.dataset.id || '')
    const version = this.data.versions.find(item => item.id === id)
    if (!id || !version || !version.isDefault) return
    wx.showModal({
      title: `覆盖 ${version.name}？`,
      content: '当前版本的内容会替换为本次改写结果，版本名和版本数量不变；历史报告仍保留。此操作不能撤销。',
      confirmText: '覆盖',
      confirmColor: '#a83b35',
      success: res => {
        if (!res.confirm) return
        this.submitAccept(id)
      },
    })
  },

  deleteVersionForOptimization(event) {
    if (this.data.versionDeletingId) return
    const id = String(event.currentTarget.dataset.id || '')
    const version = this.data.versions.find(item => item.id === id)
    if (!id || !version) return
    if (version.isDefault || version.isSource) {
      wx.showToast({ title: '当前版本和本次来源不能删除', icon: 'none' })
      return
    }
    wx.showModal({
      title: `删除 ${version.name}？`,
      content: '删除后该版本会归档，历史报告仍保留；删除后会自动继续生成定制版。',
      confirmText: '删除',
      confirmColor: '#a83b35',
      success: res => {
        if (!res.confirm) return
        this.setData({ versionDeletingId: id })
        request(`/resume/versions/${id}`, { method: 'DELETE' })
          .then(() => {
            const versions = this.data.versions.filter(item => item.id !== id)
            this.setData({ versionDeletingId: '', versions })
            wx.showToast({ title: '版本已删除', icon: 'success' })
            if (versions.length < 3) {
              this.setData({ versionSheetVisible: false })
              this.accept()
            }
          })
          .catch(err => {
            this.setData({ versionDeletingId: '' })
            if (err.status === 401) {
              clearTokens()
              wx.reLaunch({ url: '/pages/login/index' })
              return
            }
            wx.showToast({ title: err.message || '删除失败', icon: 'none' })
          })
      },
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
