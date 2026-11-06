// 职业方向：系统先给主线/探索/冲刺建议，再让用户从建议方向里选具体岗位。
// 方向只是建议，真正要投的岗位由用户在下方选择；选中后展示岗位级能力缺口。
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

const RECOMMENDATION_TONE = {
  DIRECT: 'ok',
  NEED_REPORT: 'info',
  NEED_EVIDENCE: 'warn',
  VERIFY: 'muted',
  PARSE_FIRST: 'muted',
}

const MAX_MATCHED = 8
const MAX_GAPS = 6

Page({
  data: {
    contentTop: 64,
    loading: true,
    error: '',
    profile: null,
    profileChips: [],
    items: [],
    featuredItems: [],
    familyOptions: [],
    familyPickerLabels: [],
    familyPickerIndex: 0,
    activeFamilyName: '',
    directionPickerLabels: [],
    directionPickerIndex: 0,
    activeDirectionCode: '',
    activeDirection: null,
    jobsByDirection: {},
    jobsLoading: false,
    jobsError: '',
    activeJobs: [],
    jobLabels: [],
    jobIndex: 0,
    selectedJob: null,
    selectedJobDetail: null,
    matchedCaps: [],
    gapCaps: [],
    gapMoreCount: 0,
    selectedJobScore: '',
    jobGapLoading: false,
    jobGapError: '',
    submitting: false,
    submittingAction: '',
    weeklyActions: [],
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

  /**
   * 拉方向建议后再拉前三个方向下的岗位。
   * preferredCode / preferredJobId 用于反馈或返回页面时保留用户当前选择。
   */
  load(preferredCode) {
    const keepCode = preferredCode || this.data.activeDirectionCode
    const keepJobId = this.data.selectedJob ? this.data.selectedJob.id : ''
    this.setData({ loading: true, error: '' })
    return Promise.all([
      request('/career/profile'),
      request('/career/recommendations'),
    ])
      .then(([profile, recommendation]) => {
        const items = (recommendation.items || []).map(mapDirection)
        const featured = pickFeatured(items)
        const familyOptions = buildFamilyOptions(items)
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
          ? (main ? `系统建议主线：${main.name}` : (top ? `先探索：${top.name}` : '还没有足够的方向数据'))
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
          featuredItems: featured,
          familyOptions,
          familyPickerLabels: familyOptions.map(family => family.name),
          familyPickerIndex: 0,
          activeFamilyName: familyOptions.length ? familyOptions[0].name : '',
          directionPickerLabels: [],
          directionPickerIndex: 0,
          weeklyActions,
          evidenceReady,
          headline,
          subline,
          activeDirectionCode: '',
          activeDirection: null,
          activeJobs: [],
          jobLabels: [],
          jobIndex: 0,
          selectedJob: null,
          selectedJobDetail: null,
          matchedCaps: [],
          gapCaps: [],
          gapMoreCount: 0,
          selectedJobScore: '',
          jobGapLoading: false,
          jobGapError: '',
          jobsError: '',
          jobsLoading: false,
        })
        return this.loadFeaturedJobs(featured, keepCode, keepJobId)
      })
      .catch(err => {
        this.setData({ loading: false, jobsLoading: false })
        if (err.status === 401) {
          clearTokens()
          wx.reLaunch({ url: '/pages/login/index' })
          return
        }
        this.setData({ error: err.message || '职业方向加载失败' })
      })
  },

  /** 预取前三个方向的岗位，避免用户切换方向时再等接口。 */
  loadFeaturedJobs(featured, preferredCode, preferredJobId) {
    if (!featured.length) return Promise.resolve()
    this.setData({ jobsLoading: true })
    const tasks = featured.map(item => {
      if (!item.userJobCount) return Promise.resolve([item.directionCode, []])
      return request(`/career/job-options?direction=${encodeURIComponent(item.directionCode)}`)
        .then(data => [item.directionCode, (data.jobs || []).map(mapJobOption)])
        .catch(() => [item.directionCode, []])
    })
    return Promise.all(tasks).then(results => {
      const jobsByDirection = {}
      results.forEach(entry => {
        jobsByDirection[entry[0]] = entry[1]
      })
      const preferred = this.data.items.find(item => item.directionCode === preferredCode)
      const withJobs = featured.find(item => (jobsByDirection[item.directionCode] || []).length > 0)
      const active = preferred || withJobs || featured[0]
      this.setData({ jobsByDirection, jobsLoading: false })
      if (!this.pickerTracked) {
        track('JOB_PICKER_VIEW', { source: 'CAREER' })
        this.pickerTracked = true
      }
      if (active) this.activateDirection(active.directionCode, preferredJobId)
    })
  },

  /** 切换方向时重新绑定岗位选择器；非前三个方向按需拉取岗位。 */
  activateDirection(directionCode, preferredJobId) {
    const direction = this.data.items.find(item => item.directionCode === directionCode)
      || this.data.featuredItems.find(item => item.directionCode === directionCode)
    if (!direction) return
    const cached = this.data.jobsByDirection[directionCode]
    if (cached) {
      this.bindDirection(direction, cached, preferredJobId)
      return
    }
    this.setData({
      activeDirectionCode: directionCode,
      activeDirection: direction,
      ...this.pickerState(direction),
      activeJobs: [],
      jobLabels: [],
      jobIndex: 0,
      selectedJob: null,
      selectedJobDetail: null,
      matchedCaps: [],
      gapCaps: [],
      gapMoreCount: 0,
      selectedJobScore: '',
      jobGapLoading: false,
      jobGapError: '',
      jobsLoading: true,
      jobsError: '',
    })
    request(`/career/job-options?direction=${encodeURIComponent(directionCode)}`)
      .then(data => {
        if (this.data.activeDirectionCode !== directionCode) return
        const jobs = (data.jobs || []).map(mapJobOption)
        const jobsByDirection = { ...this.data.jobsByDirection, [directionCode]: jobs }
        this.setData({ jobsByDirection })
        this.bindDirection(direction, jobs, preferredJobId)
      })
      .catch(err => {
        if (this.data.activeDirectionCode !== directionCode) return
        this.setData({
          jobsLoading: false,
          jobsError: err.message || '这个方向的岗位加载失败',
        })
      })
  },

  /** 绑定方向与岗位列表；没有岗位时保留方向分，下面显示导入入口。 */
  bindDirection(direction, rawJobs, preferredJobId) {
    const jobs = rawJobs.map(job => ({ ...job, directionName: direction.name }))
    let index = preferredJobId ? jobs.findIndex(job => job.id === preferredJobId) : 0
    if (index < 0) index = 0
    const selected = jobs[index] || null
    this.setData({
      activeDirectionCode: direction.directionCode,
      activeDirection: direction,
      ...this.pickerState(direction),
      jobsLoading: false,
      jobsError: '',
      activeJobs: jobs,
      jobLabels: jobs.map(job => job.label),
      jobIndex: index,
      selectedJob: selected,
      selectedJobDetail: null,
      matchedCaps: [],
      gapCaps: [],
      gapMoreCount: 0,
      selectedJobScore: '',
      jobGapError: '',
    })
    if (selected) this.loadJobGap(selected)
  },

  pickerState(direction) {
    let familyIndex = this.data.familyOptions.findIndex(family => family.code === direction.familyCode)
    if (familyIndex < 0) familyIndex = 0
    const family = this.data.familyOptions[familyIndex]
    const directions = family ? family.directions : [direction]
    let directionIndex = directions.findIndex(item => item.directionCode === direction.directionCode)
    if (directionIndex < 0) directionIndex = 0
    return {
      familyPickerIndex: familyIndex,
      activeFamilyName: family ? family.name : direction.familyName,
      directionPickerLabels: directions.map(item => `${item.name}（${item.score}）`),
      directionPickerIndex: directionIndex,
    }
  },

  onFamilyPickerChange(event) {
    const index = Number(event.detail.value)
    const family = this.data.familyOptions[index]
    if (!family || !family.directions.length) return
    if (family.code === (this.data.activeDirection && this.data.activeDirection.familyCode)) return
    track('JOB_PICKER_FAMILY_SELECT', { source: 'CAREER' })
    const current = this.data.activeDirection
    const target = family.directions.find(item => item.directionCode === (current && current.directionCode))
      || family.directions[0]
    if (target) this.activateDirection(target.directionCode)
  },

  onDirectionPickerChange(event) {
    const family = this.data.familyOptions[this.data.familyPickerIndex]
    if (!family) return
    const index = Number(event.detail.value)
    const item = family.directions[index]
    if (!item || item.directionCode === this.data.activeDirectionCode) return
    track('JOB_PICKER_DIRECTION_SELECT', { directionCode: item.directionCode, source: 'CAREER' })
    this.activateDirection(item.directionCode)
  },

  retryJobs() {
    if (this.data.activeDirectionCode) this.activateDirection(this.data.activeDirectionCode)
  },

  selectFeaturedDirection(event) {
    const code = event.currentTarget.dataset.code
    if (!code || code === this.data.activeDirectionCode) return
    track('JOB_PICKER_DIRECTION_SELECT', { directionCode: code, source: 'CAREER' })
    this.activateDirection(code)
  },

  onJobPickerChange(event) {
    const index = Number(event.detail.value)
    const job = this.data.activeJobs[index]
    if (!job) return
    this.setData({
      jobIndex: index,
      selectedJob: job,
      selectedJobDetail: null,
      matchedCaps: [],
      gapCaps: [],
      gapMoreCount: 0,
      selectedJobScore: '',
      jobGapError: '',
    })
    this.loadJobGap(job)
  },

  /** 用岗位能力标签和简历证据做岗位级对照，不生成报告。 */
  loadJobGap(job) {
    if (!job) return
    if (!job.ready) {
      this.setData({
        jobGapLoading: false,
        jobGapError: job.parseText === '解析失败'
          ? '岗位解析失败，先到岗位详情重新解析。'
          : '岗位还没有解析完成，先到岗位详情完成解析。',
      })
      return
    }
    this.setData({
      jobGapLoading: true,
      jobGapError: '',
      matchedCaps: [],
      gapCaps: [],
      gapMoreCount: 0,
    })
    request(`/jobs/${job.id}`)
      .then(detail => {
        if (!this.data.selectedJob || this.data.selectedJob.id !== job.id) return
        const caps = dedupeCapabilities(detail.capabilities || [])
        const userCodes = new Set((this.data.profile.capabilities || []).map(item => item.code))
        const matched = caps.filter(item => userCodes.has(item.code))
        const gaps = caps
          .filter(item => !userCodes.has(item.code))
          .sort((a, b) => b.importance - a.importance || a.name.localeCompare(b.name))
        const latestScore = detail.match_score != null
          ? detail.match_score
          : (detail.latest_report ? detail.latest_report.score : null)
        const requirementCount = (detail.requirements || []).length
        this.setData({
          selectedJobDetail: detail,
          matchedCaps: matched.slice(0, MAX_MATCHED),
          gapCaps: gaps.slice(0, MAX_GAPS),
          gapMoreCount: Math.max(0, gaps.length - MAX_GAPS),
          selectedJobScore: latestScore == null ? '' : String(latestScore),
          jobGapLoading: false,
          jobGapError: caps.length
            ? ''
            : (requirementCount
              ? `岗位有 ${requirementCount} 条要求，能力标签还在生成中。`
              : '这个岗位还没有能力要求。'),
        })
      })
      .catch(err => {
        if (!this.data.selectedJob || this.data.selectedJob.id !== job.id) return
        this.setData({
          jobGapLoading: false,
          jobGapError: err.message || '岗位要求加载失败',
        })
      })
  },

  handleSelectedJobAction(event) {
    const action = event.detail.action
    if (action === 'OPTIMIZE') {
      this.optimizeSelectedJob()
      return
    }
    this.generateSelectedReport()
  },

  generateSelectedReport() {
    const job = this.data.selectedJob
    if (!job) return
    if (!job.ready) {
      wx.showToast({ title: '岗位还没有解析完成', icon: 'none' })
      return
    }
    if (this.data.submitting) return
    this.setData({ submitting: true, submittingAction: 'REPORT' })
    request(`/jobs/${job.id}/match`, { method: 'POST', data: { engine: 'RULE' } })
      .then(report => {
        this.setData({ submitting: false, submittingAction: '' })
        track('REPORT_GENERATE', {
          jobId: job.id,
          directionCode: this.data.activeDirectionCode,
          source: 'CAREER',
        })
        wx.navigateTo({ url: `/pages/report/index?id=${report.id}&source=CAREER&direction=${encodeURIComponent(this.data.activeDirectionCode)}` })
      })
      .catch(err => {
        this.setData({ submitting: false, submittingAction: '' })
        wx.showModal({
          title: '暂时不能生成报告',
          content: err.message || '请先在岗位详情里补齐能力条目',
          confirmText: '去岗位详情',
          success: res => {
            if (res.confirm) wx.navigateTo({ url: `/pages/job-detail/index?id=${job.id}` })
          },
        })
      })
  },

  optimizeSelectedJob() {
    const job = this.data.selectedJob
    if (!job) return
    if (!job.ready) {
      wx.showToast({ title: '岗位还没有解析完成', icon: 'none' })
      return
    }
    if (this.data.submitting) return
    this.setData({ submitting: true, submittingAction: 'OPTIMIZE' })
    request(`/jobs/${job.id}/match`, { method: 'POST', data: { engine: 'RULE' } })
      .then(report => {
        this.setData({ submitting: false, submittingAction: '' })
        if (!report.resume_version_id) {
          wx.showToast({ title: '报告缺少简历版本信息', icon: 'none' })
          return
        }
        track('REPORT_GENERATE', {
          jobId: job.id,
          directionCode: this.data.activeDirectionCode,
          source: 'CAREER',
        })
        track('OPTIMIZE_START', {
          jobId: job.id,
          directionCode: this.data.activeDirectionCode,
          source: 'CAREER',
        })
        const title = encodeURIComponent(job.title || '')
        wx.navigateTo({
          url: `/pages/resume-optimize/index?report_id=${report.id}&job_id=${job.id}`
            + `&source_version_id=${report.resume_version_id}&title=${title}`,
        })
      })
      .catch(err => {
        this.setData({ submitting: false, submittingAction: '' })
        wx.showModal({
          title: '暂时不能进入定制优化',
          content: err.message || '请先在岗位详情里补齐能力条目',
          confirmText: '去岗位详情',
          success: res => {
            if (res.confirm) wx.navigateTo({ url: `/pages/job-detail/index?id=${job.id}` })
          },
        })
      })
  },

  openSelectedJob() {
    const job = this.data.selectedJob
    if (!job) return
    track('DIRECTION_JOB_CLICK', {
      jobId: job.id,
      directionCode: this.data.activeDirectionCode,
      source: 'CAREER',
    })
    wx.navigateTo({ url: `/pages/job-detail/index?id=${job.id}` })
  },

  goImportJobs() {
    wx.navigateTo({ url: '/pages/jobs/index?import=1' })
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
        this.load(this.data.activeDirectionCode)
      })
      .catch(err => {
        this.setData({ capabilitySaving: '' })
        wx.showToast({ title: err.message || '能力修正失败', icon: 'none' })
      })
  },

  setFeedback(event) {
    const feedback = event.currentTarget.dataset.value
    const item = this.data.activeDirection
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
        this.load(item.directionCode)
      })
      .catch(err => {
        this.feedbackSaving = false
        wx.showToast({ title: err.message || '反馈保存失败', icon: 'none' })
      })
  },

  openCapabilities() {
    const item = this.data.activeDirection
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

/** 按职业大类分组，组内方向保持推荐分排序。 */
function buildFamilyOptions(items) {
  const byCode = new Map()
  items.forEach(item => {
    if (!byCode.has(item.familyCode)) {
      byCode.set(item.familyCode, {
        code: item.familyCode,
        name: item.familyName,
        directions: [],
      })
    }
    byCode.get(item.familyCode).directions.push(item)
  })
  return Array.from(byCode.values())
}

/** 前三个方向：主线优先，再补两个最接近的探索/冲刺方向。 */
function pickFeatured(items) {
  const picked = []
  const main = items.find(item => item.category === 'MAIN')
  if (main) picked.push(main)
  for (const item of items) {
    if (picked.length >= 3) break
    if (picked.includes(item) || item.category === 'NOT_RECOMMENDED') continue
    picked.push(item)
  }
  if (picked.length < 3) {
    for (const item of items) {
      if (picked.length >= 3) break
      if (!picked.includes(item)) picked.push(item)
    }
  }
  return picked.slice(0, 3)
}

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
    reasonText: reasons[0] || '',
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

function mapJobOption(job) {
  const meta = [job.company, job.city, job.salary_range].filter(Boolean).join(' · ')
  return {
    id: String(job.id),
    title: job.title || '待解析岗位',
    company: job.company || '',
    city: job.city || '',
    salary: job.salary_range || '',
    meta: meta || '等待解析岗位信息',
    label: [job.title || '待解析岗位', job.company, job.city].filter(Boolean).join(' · '),
    score: job.match_score == null ? '' : String(job.match_score),
    decision: job.decision || '',
    pending: Boolean(job.direction_pending),
    ready: Boolean(job.ready),
    parseText: job.ready ? '可生成报告' : (job.parse_status === 'FAILED' ? '解析失败' : '解析中'),
    recommendationLabel: job.recommendation_label || '',
    recommendationText: job.recommendation_text || '',
    recommendationTone: RECOMMENDATION_TONE[job.recommendation_label] || 'muted',
    recommendationReason: job.recommendation_reason || '',
    recommendationGaps: job.recommendation_gaps || [],
  }
}

function dedupeCapabilities(raw) {
  const merged = {}
  ;(raw || []).forEach(capability => {
    if (!capability || !capability.code) return
    const importance = Number(capability.importance) || 1
    const current = merged[capability.code]
    if (!current || importance > current.importance) {
      const hint = capability.requirement_content || capability.requirementContent || ''
      merged[capability.code] = {
        code: capability.code,
        name: capability.name || capability.code,
        importance,
        tierText: importance >= 3 ? '核心' : '加分',
        hint: hint.length > 72 ? `${hint.slice(0, 72)}…` : hint,
      }
    }
  })
  return Object.keys(merged).map(code => merged[code])
}
