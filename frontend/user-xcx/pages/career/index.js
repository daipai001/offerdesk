// 职业方向：从简历证据和公共岗位能力判断主线/探索/冲刺方向。
const { request, getTokens, clearTokens } = require('../../utils/request')
const { getContentTop } = require('../../utils/layout')
const { track } = require('../../utils/track')

const CATEGORY_META = {
  MAIN: { text: '主线', tone: 'main' },
  EXPLORE: { text: '探索', tone: 'explore' },
  SPRINT: { text: '冲刺', tone: 'sprint' },
  NOT_RECOMMENDED: { text: '不建议', tone: 'muted' },
}

const MODE_TEXT = {
  OBSERVED: '公共岗位统计',
  BASELINE: '数据积累中 · 基础参考',
  JOB_REFERENCE: '本次岗位参考',
}

const FEEDBACK_META = {
  INTERESTED: { text: '已标记感兴趣', tone: 'interested' },
  NOT_INTERESTED: { text: '已标记不感兴趣', tone: 'not-interested' },
  APPLIED: { text: '已标记已投递', tone: 'applied' },
}

Page({
  data: {
    contentTop: 64,
    loading: true,
    error: '',
    profile: null,
    profileChips: [],
    items: [],
    visibleItems: [],
    weeklyActions: [],
    showAll: false,
    evidenceReady: false,
    headline: '',
    subline: '',
    sheetVisible: false,
    sheetTitle: '',
    sheetMode: '',
    sheetItems: [],
    sheetLoading: false,
    sheetError: '',
    capabilitySheetVisible: false,
    capabilitySaving: '',
    capabilityRows: [],
    capabilityConfirmedCount: 0,
    capabilityExcludedRows: [],
  },

  onLoad() {
    this.setData({ contentTop: getContentTop() })
  },

  onShow() {
    if (!getTokens()) {
      wx.reLaunch({ url: '/pages/login/index' })
      return
    }
    if (!this.viewTracked) {
      track('CAREER_PAGE_VIEW', { source: 'CAREER' })
      this.viewTracked = true
    }
    this.load()
  },

  onPullDownRefresh() {
    this.load().then(() => wx.stopPullDownRefresh())
  },

  goBack() {
    wx.navigateBack()
  },

  load() {
    this.setData({ loading: true, error: '' })
    return Promise.all([
      request('/career/profile'),
      request('/career/recommendations'),
    ])
      .then(([profile, recommendation]) => {
        const items = (recommendation.items || []).map(mapDirection)
        const weeklyActions = (recommendation.weekly_actions || []).map((action, index) => ({
          index: index + 1,
          text: action.text,
          kind: action.kind,
          directionCode: action.direction_code,
        }))
        const profileChips = (profile.capabilities || [])
          .slice(0, 12)
          .map(item => ({
            name: item.name,
            level: item.evidence_level,
            confidence: item.confidence,
            confirmed: Boolean(item.confirmed),
          }))
        const main = items.find(item => item.category === 'MAIN')
        const top = main || items[0]
        const evidenceReady = Boolean(recommendation.evidence_ready)
        const headline = evidenceReady
          ? (main ? `主线：${main.name}` : (top ? `先探索：${top.name}` : '还没有足够的方向数据'))
          : '先补一条能验证的能力证据'
        const subline = !evidenceReady
          ? '简历里还没有可匹配的能力条目。先补充项目、实习或技能证据，方向分数才会稳定。'
          : (top
            ? `匹配分 ${top.score} · 置信度 ${top.confidenceLabel}${top.accumulating ? ' · 公共数据积累中' : ''}`
            : '')
        this.setData({
          loading: false,
          profile,
          profileChips,
          items,
          visibleItems: items.slice(0, 5),
          weeklyActions,
          showAll: false,
          evidenceReady,
          headline,
          subline,
        })
      })
      .catch(err => {
        this.setData({ loading: false })
        if (err.status === 401) {
          clearTokens()
          wx.reLaunch({ url: '/pages/login/index' })
          return
        }
        this.setData({ error: err.message || '职业方向加载失败' })
      })
  },

  toggleAll() {
    const showAll = !this.data.showAll
    this.setData({
      showAll,
      visibleItems: showAll ? this.data.items : this.data.items.slice(0, 5),
    })
  },

  goResume() {
    wx.navigateTo({ url: '/pages/resume/index' })
  },

  openProfileCapabilities() {
    const profile = this.data.profile
    if (!profile) return
    const rows = (profile.capabilities || []).map(item => ({
      code: item.code,
      name: item.name,
      level: item.evidence_level,
      confidence: item.confidence,
      confidenceText: item.confidence ? `${Math.round(item.confidence * 100)}%` : '',
      confirmed: Boolean(item.confirmed),
      status: 'ACTIVE',
    }))
    const excludedRows = (profile.excluded || []).map(item => ({
      code: item.code,
      name: item.name,
      level: 'EXCLUDED',
      confidence: 0,
      confidenceText: '',
      confirmed: false,
      status: 'EXCLUDED',
    }))
    this.setData({
      capabilitySheetVisible: true,
      capabilityRows: rows,
      capabilityExcludedRows: excludedRows,
      capabilityConfirmedCount: rows.filter(item => item.confirmed).length,
    })
  },

  closeProfileCapabilities() {
    if (this.data.capabilitySaving) return
    this.setData({ capabilitySheetVisible: false })
  },

  setCapabilityAction(event) {
    const code = event.currentTarget.dataset.code
    const action = event.currentTarget.dataset.action
    if (!code || !action || this.data.capabilitySaving) return
    this.setData({ capabilitySaving: code })
    request(`/career/profile/capabilities/${encodeURIComponent(code)}`, {
      method: 'PATCH',
      data: { action },
    })
      .then(() => {
        this.setData({ capabilitySaving: '', capabilitySheetVisible: false })
        wx.showToast({
          title: action === 'EXCLUDE' ? '已排除这项能力' : (action === 'CLEAR' ? '已恢复自动证据' : '已确认这项能力'),
          icon: 'none',
        })
        this.load()
      })
      .catch(err => {
        this.setData({ capabilitySaving: '' })
        wx.showToast({ title: err.message || '能力修正失败', icon: 'none' })
      })
  },

  openDirectionJobs(event) {
    const item = this.data.items[event.currentTarget.dataset.index]
    if (!item) return
    track('DIRECTION_JOB_CLICK', { directionCode: item.directionCode, source: 'CAREER' })
    wx.navigateTo({
      url: `/pages/job-picker/index?family=${encodeURIComponent(item.familyCode)}`
        + `&direction=${encodeURIComponent(item.directionCode)}`,
    })
  },

  setFeedback(event) {
    const index = Number(event.currentTarget.dataset.index)
    const feedback = event.currentTarget.dataset.value
    const item = this.data.items[index]
    if (!item || !feedback || item.feedback === feedback) return
    if (this.feedbackSaving) return
    this.feedbackSaving = true
    request('/career/feedback', {
      method: 'POST',
      data: {
        direction_code: item.directionCode,
        feedback,
      },
    })
      .then(() => {
        this.feedbackSaving = false
        track('DIRECTION_FEEDBACK', { directionCode: item.directionCode, source: 'CAREER' })
        wx.showToast({ title: '方向反馈已记录', icon: 'none' })
        this.load()
      })
      .catch(err => {
        this.feedbackSaving = false
        wx.showToast({ title: err.message || '反馈保存失败', icon: 'none' })
      })
  },

  openCapabilities(event) {
    const item = this.data.items[event.currentTarget.dataset.index]
    if (!item) return
    track('DIRECTION_CAPABILITY_VIEW', { directionCode: item.directionCode, source: 'CAREER' })
    this.setData({
      sheetVisible: true,
      sheetTitle: `${item.name} · 常见能力`,
      sheetMode: '',
      sheetItems: [],
      sheetLoading: true,
      sheetError: '',
    })
    request(`/career/directions/${encodeURIComponent(item.directionCode)}/capabilities`)
      .then(data => {
        const sheetItems = (data.capabilities || []).map(capability => ({
          name: capability.name,
          tier: capability.tier,
          label: capability.label,
        }))
        this.setData({
          sheetLoading: false,
          sheetMode: MODE_TEXT[data.mode] || '基础参考',
          sheetItems,
        })
      })
      .catch(err => {
        this.setData({
          sheetLoading: false,
          sheetError: err.message || '常见能力加载失败',
        })
      })
  },

  closeCapabilities() {
    if (this.data.sheetLoading) return
    this.setData({ sheetVisible: false })
  },

  noop() {},
})

function mapDirection(item) {
  const meta = CATEGORY_META[item.category] || CATEGORY_META.NOT_RECOMMENDED
  const reasons = (item.reasons || []).slice(0, 4)
  const feedbackMeta = FEEDBACK_META[item.feedback] || null
  return {
    directionCode: item.direction_code,
    name: item.direction_name,
    familyCode: item.family_code,
    familyName: item.family_name,
    category: item.category,
    categoryText: item.category_label || meta.text,
    tone: meta.tone,
    score: item.score,
    confidenceLabel: item.confidence_label || '',
    accumulating: Boolean(item.accumulating),
    coverageText: `核心 ${item.core_covered}/${item.core_total} · 重要 ${item.important_covered}/${item.important_total}`,
    userJobCount: item.user_job_count || 0,
    feedback: item.feedback || '',
    feedbackText: feedbackMeta ? feedbackMeta.text : '',
    feedbackTone: feedbackMeta ? feedbackMeta.tone : '',
    feedbackSelected: Boolean(item.feedback),
    reasons,
    strengths: (item.strengths || []).slice(0, 4),
    gaps: (item.gaps || []).slice(0, 2),
    neighbors: (item.neighbors || []).slice(0, 3).map(neighbor => ({
      directionCode: neighbor.direction_code,
      directionName: neighbor.direction_name,
      overlapPercent: neighbor.overlap_percent,
      sharedCount: neighbor.shared_count,
      gapCount: neighbor.gap_count,
    })),
    modeText: item.accumulating ? MODE_TEXT.BASELINE : MODE_TEXT.OBSERVED,
  }
}
