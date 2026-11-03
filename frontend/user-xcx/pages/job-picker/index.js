// 三级岗位选择器：职业大类 → 细分方向 → 具体岗位。
// 第三步不再平铺所有岗位，而是用选择框选中一个岗位，再展示岗位级能力缺口。
const { request, getTokens, clearTokens } = require('../../utils/request')
const { getContentTop } = require('../../utils/layout')
const { track } = require('../../utils/track')

const MAX_MATCHED = 8
const MAX_GAPS = 6

const RECOMMENDATION_TONE = {
  DIRECT: 'ok',
  NEED_REPORT: 'info',
  NEED_EVIDENCE: 'warn',
  VERIFY: 'muted',
  PARSE_FIRST: 'muted',
}

Page({
  data: {
    contentTop: 64,
    step: 1,
    families: [],
    familyCode: '',
    familyName: '',
    directions: [],
    directionCode: '',
    directionName: '',
    pendingCount: 0,
    pendingMode: false,
    jobs: [],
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
    q: '',
    total: 0,
    loading: true,
    submitting: false,
    submittingAction: '',
    error: '',
  },

  onLoad(options) {
    this.setData({
      contentTop: getContentTop(),
      familyCode: options.family || '',
      directionCode: options.direction || '',
    })
    this.pendingFamily = options.family || ''
    this.pendingDirection = options.direction || ''
  },

  onShow() {
    if (!getTokens()) {
      wx.reLaunch({ url: '/pages/login/index' })
      return
    }
    if (!this.viewTracked) {
      track('JOB_PICKER_VIEW', { source: 'JOB_PICKER' })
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

  /** 用户能力只取一次，后续切换岗位复用。 */
  loadProfile() {
    if (this.profilePromise) return this.profilePromise
    this.profilePromise = request('/career/profile')
      .then(profile => {
        this.profileCapabilities = profile.capabilities || []
        return this.profileCapabilities
      })
      .catch(() => {
        this.profileCapabilities = []
        return []
      })
    return this.profilePromise
  },

  /** 拉取大类计数；选中方向后同时返回该方向下的岗位。silent 用于搜索时不打断输入焦点。 */
  load(silent = false) {
    const family = this.data.familyCode
    const direction = this.data.directionCode
    const q = this.data.q
    let url = '/career/job-options'
    const params = []
    if (family) params.push(`family=${encodeURIComponent(family)}`)
    if (direction) params.push(`direction=${encodeURIComponent(direction)}`)
    if (q) params.push(`q=${encodeURIComponent(q)}`)
    if (params.length) url += `?${params.join('&')}`

    if (!silent) this.setData({ loading: true, error: '' })
    else this.setData({ error: '' })
    return Promise.all([request(url), this.loadProfile()])
      .then(([data]) => {
        const families = (data.families || []).map(item => ({
          code: item.code,
          name: item.name,
          jobCount: item.job_count || 0,
          pendingCount: item.pending_count || 0,
          directions: (item.directions || []).map(directionItem => ({
            code: directionItem.code,
            name: directionItem.name,
            jobCount: directionItem.job_count || 0,
          })),
        }))
        this.setData({ families })
        this.applySelection(data)
      })
      .catch(err => {
        this.setData({ loading: false, jobsLoading: false })
        if (err.status === 401) {
          clearTokens()
          wx.reLaunch({ url: '/pages/login/index' })
          return
        }
        this.setData({ error: err.message || '岗位选择器加载失败' })
      })
  },

  /** 用后端返回的大类/方向补全名称；首次进入时回填外部带入的筛选。 */
  applySelection(data) {
    const familyCode = data.family_code || this.data.familyCode
    const directionCode = data.direction_code || this.data.directionCode
    const family = (data.families || []).find(item => item.code === familyCode)
    if (!family) {
      this.setData({
        loading: false,
        step: 1,
        familyCode: '',
        familyName: '',
        directionCode: '',
        directionName: '',
        directions: [],
        jobs: [],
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
        pendingCount: 0,
        total: 0,
      })
      return
    }

    const directions = (family.directions || []).map(item => ({
      code: item.code,
      name: item.name,
      jobCount: item.job_count || 0,
    }))
    let directionName = ''
    if (directionCode) {
      const direction = directions.find(item => item.code === directionCode)
      directionName = direction ? direction.name : ''
    }
    const pendingMode = !directionCode && this.data.pendingMode
    if (pendingMode) directionName = '方向待确认'
    const jobs = (data.jobs || []).map(job => ({
      ...mapJob(job),
      directionName,
    }))
    this.setData({
      loading: false,
      step: directionCode || pendingMode ? 3 : 2,
      familyCode: family.code,
      familyName: family.name,
      directions,
      directionCode: directionCode || '',
      directionName,
      pendingMode,
      pendingCount: family.pending_count || 0,
      jobs,
      jobLabels: jobs.map(job => job.label),
      total: data.total || jobs.length,
    }, () => this.ensureJobSelection())
  },

  /** 保持当前岗位；岗位被搜索过滤掉时回到第一个。 */
  ensureJobSelection() {
    const jobs = this.data.jobs
    if (!jobs.length) {
      this.setData({
        selectedJob: null,
        selectedJobDetail: null,
        matchedCaps: [],
        gapCaps: [],
        gapMoreCount: 0,
        selectedJobScore: '',
        jobGapLoading: false,
        jobGapError: '',
        jobIndex: 0,
      })
      return
    }
    const currentId = this.data.selectedJob ? this.data.selectedJob.id : ''
    let index = currentId ? jobs.findIndex(job => job.id === currentId) : 0
    if (index < 0) index = 0
    const selected = jobs[index]
    this.setData({ jobIndex: index, selectedJob: selected })
    this.loadJobGap(selected)
  },

  onJobPickerChange(event) {
    const index = Number(event.detail.value)
    const job = this.data.jobs[index]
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

  /** 岗位能力标签 vs 当前简历证据，不生成报告。 */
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
    Promise.all([request(`/jobs/${job.id}`), this.loadProfile()])
      .then(([detail, capabilities]) => {
        if (!this.data.selectedJob || this.data.selectedJob.id !== job.id) return
        const caps = dedupeCapabilities(detail.capabilities || [])
        const userCodes = new Set((capabilities || []).map(item => item.code))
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

  selectFamily(event) {
    const code = event.currentTarget.dataset.code
    const family = this.data.families.find(item => item.code === code)
    if (!family) return
    if (this.data.familyCode === code && this.data.step === 2) return
    track('JOB_PICKER_FAMILY_SELECT', { source: 'JOB_PICKER' })
    this.setData({
      familyCode: code,
      familyName: family.name,
      directionCode: '',
      directionName: '',
      jobs: [],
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
      step: 2,
      q: '',
      pendingMode: false,
    }, () => this.load())
  },

  selectDirection(event) {
    const code = event.currentTarget.dataset.code
    const direction = this.data.directions.find(item => item.code === code)
    if (!direction) return
    track('JOB_PICKER_DIRECTION_SELECT', {
      directionCode: code,
      source: 'JOB_PICKER',
    })
    this.setData({
      directionCode: code,
      directionName: direction.name,
      jobs: [],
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
      step: 3,
      q: '',
      pendingMode: false,
    }, () => this.load())
  },

  /** 大类下存在无法归类的岗位时，允许进入「方向待确认」查看。 */
  selectPending() {
    if (!this.data.pendingCount) return
    this.setData({
      directionCode: '',
      directionName: '方向待确认',
      jobs: [],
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
      step: 3,
      q: '',
      pendingMode: true,
    }, () => this.load())
  },

  backToFamilies() {
    this.setData({
      familyCode: '',
      familyName: '',
      directionCode: '',
      directionName: '',
      directions: [],
      jobs: [],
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
      pendingCount: 0,
      pendingMode: false,
      step: 1,
      q: '',
    }, () => this.load())
  },

  backToDirections() {
    this.setData({
      directionCode: '',
      directionName: '',
      jobs: [],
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
      step: 2,
      q: '',
      pendingMode: false,
    }, () => this.load())
  },

  onSearchInput(event) {
    const q = event.detail.value
    this.setData({ q })
    if (this.searchTimer) clearTimeout(this.searchTimer)
    this.searchTimer = setTimeout(() => this.load(true), 260)
  },

  clearSearch() {
    if (!this.data.q) return
    this.setData({ q: '' }, () => this.load(true))
  },

  openJob() {
    const job = this.data.selectedJob
    if (!job) return
    track('RECOMMENDED_JOB_CLICK', {
      jobId: job.id,
      directionCode: this.data.directionCode,
      source: 'JOB_PICKER',
    })
    wx.navigateTo({ url: `/pages/job-detail/index?id=${job.id}` })
  },

  handleJobAction(event) {
    const action = event.detail.action
    if (action === 'OPTIMIZE') {
      this.optimizeJob()
      return
    }
    this.generateReport()
  },

  /** 选中岗位后直接生成报告。 */
  generateReport() {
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
          directionCode: job.directionCode || this.data.directionCode,
          source: 'JOB_PICKER',
        })
        wx.navigateTo({ url: `/pages/report/index?id=${report.id}&source=JOB_PICKER&direction=${encodeURIComponent(job.directionCode || this.data.directionCode)}` })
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

  /** 岗位定制优化也从这个选择器进入：先生成报告，再带报告和简历版本进入优化页。 */
  optimizeJob() {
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
          directionCode: job.directionCode || this.data.directionCode,
          source: 'JOB_PICKER',
        })
        track('OPTIMIZE_START', {
          jobId: job.id,
          directionCode: job.directionCode || this.data.directionCode,
          source: 'JOB_PICKER',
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

  goImport() {
    wx.navigateTo({ url: '/pages/jobs/index?import=1' })
  },

  onUnload() {
    if (this.searchTimer) clearTimeout(this.searchTimer)
    this.searchTimer = null
  },
})

function mapJob(job) {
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
    directionCode: job.direction_code || '',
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
