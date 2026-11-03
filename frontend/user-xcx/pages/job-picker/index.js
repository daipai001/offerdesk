// 三级岗位选择器：职业大类 → 细分方向 → 具体岗位。
// 入口：岗位页「按方向选岗」、方向页「准备投这个方向」。
const { request, getTokens, clearTokens } = require('../../utils/request')
const { getContentTop } = require('../../utils/layout')
const { track } = require('../../utils/track')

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

  /** 拉取大类计数；选中方向后同时返回该方向下的岗位。 */
  load() {
    const family = this.data.familyCode
    const direction = this.data.directionCode
    const q = this.data.q
    let url = '/career/job-options'
    const params = []
    if (family) params.push(`family=${encodeURIComponent(family)}`)
    if (direction) params.push(`direction=${encodeURIComponent(direction)}`)
    if (q) params.push(`q=${encodeURIComponent(q)}`)
    if (params.length) url += `?${params.join('&')}`

    this.setData({ loading: true, error: '' })
    return request(url)
      .then(data => {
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
        this.setData({ loading: false })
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
    const jobs = (data.jobs || []).map(mapJob)
    this.setData({
      loading: false,
      step: directionCode || pendingMode ? 3 : 2,
      familyCode: family.code,
      familyName: family.name,
      directions,
      directionCode: directionCode || '',
      directionName: pendingMode ? '方向待确认' : directionName,
      pendingMode,
      pendingCount: family.pending_count || 0,
      jobs,
      total: data.total || jobs.length,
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
      step: 2,
      q: '',
      pendingMode: false,
    }, () => this.load())
  },

  onSearchInput(event) {
    const q = event.detail.value
    this.setData({ q })
    if (this.searchTimer) clearTimeout(this.searchTimer)
    this.searchTimer = setTimeout(() => this.load(), 260)
  },

  clearSearch() {
    if (!this.data.q) return
    this.setData({ q: '' }, () => this.load())
  },

  openJob(event) {
    const id = event.currentTarget.dataset.id
    const job = this.data.jobs.find(item => item.id === id)
    track('RECOMMENDED_JOB_CLICK', {
      jobId: id,
      directionCode: job ? job.directionCode : this.data.directionCode,
      source: 'JOB_PICKER',
    })
    wx.navigateTo({ url: `/pages/job-detail/index?id=${id}` })
  },

  /** 选中岗位后直接生成报告，仍走现有的规则匹配接口。 */
  generateReport(event) {
    const id = event.currentTarget.dataset.id
    const job = this.data.jobs.find(item => item.id === id)
    if (!job) return
    if (!job.ready) {
      wx.showToast({ title: '岗位还没有解析完成', icon: 'none' })
      return
    }
    if (this.data.submitting) return
    this.setData({ submitting: true, submittingAction: 'REPORT' })
    request(`/jobs/${id}/match`, { method: 'POST', data: { engine: 'RULE' } })
      .then(report => {
        this.setData({ submitting: false, submittingAction: '' })
        track('REPORT_GENERATE', {
          jobId: id,
          directionCode: job.directionCode || this.data.directionCode,
          source: 'JOB_PICKER',
        })
        wx.navigateTo({ url: `/pages/report/index?id=${report.id}&source=JOB_PICKER` })
      })
      .catch(err => {
        this.setData({ submitting: false, submittingAction: '' })
        wx.showModal({
          title: '暂时不能生成报告',
          content: err.message || '请先在岗位详情里补齐能力条目',
          confirmText: '去岗位详情',
          success: res => {
            if (res.confirm) wx.navigateTo({ url: `/pages/job-detail/index?id=${id}` })
          },
        })
      })
  },

  /** 岗位定制优化也从这个选择器进入：先生成报告，再带报告和简历版本进入优化页。 */
  optimizeJob(event) {
    const id = event.currentTarget.dataset.id
    const job = this.data.jobs.find(item => item.id === id)
    if (!job) return
    if (!job.ready) {
      wx.showToast({ title: '岗位还没有解析完成', icon: 'none' })
      return
    }
    if (this.data.submitting) return
    this.setData({ submitting: true, submittingAction: 'OPTIMIZE' })
    request(`/jobs/${id}/match`, { method: 'POST', data: { engine: 'RULE' } })
      .then(report => {
        this.setData({ submitting: false, submittingAction: '' })
        if (!report.resume_version_id) {
          wx.showToast({ title: '报告缺少简历版本信息', icon: 'none' })
          return
        }
        track('REPORT_GENERATE', {
          jobId: id,
          directionCode: job.directionCode || this.data.directionCode,
          source: 'JOB_PICKER',
        })
        track('OPTIMIZE_START', {
          jobId: id,
          directionCode: job.directionCode || this.data.directionCode,
          source: 'JOB_PICKER',
        })
        const title = encodeURIComponent(job.title || '')
        wx.navigateTo({
          url: `/pages/resume-optimize/index?report_id=${report.id}&job_id=${id}`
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
            if (res.confirm) wx.navigateTo({ url: `/pages/job-detail/index?id=${id}` })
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
  const recommendationTone = {
    DIRECT: 'ok',
    NEED_REPORT: 'info',
    NEED_EVIDENCE: 'warn',
    VERIFY: 'muted',
    PARSE_FIRST: 'muted',
  }[job.recommendation_label] || 'muted'
  return {
    id: job.id,
    title: job.title || '待解析岗位',
    company: job.company || '',
    city: job.city || '',
    salary: job.salary_range || '',
    meta: meta || '等待解析岗位信息',
    score: job.match_score === null || job.match_score === undefined ? '' : job.match_score,
    decision: job.decision || '',
    pending: Boolean(job.direction_pending),
    ready: Boolean(job.ready),
    parseText: job.ready ? '可生成报告' : (job.parse_status === 'FAILED' ? '解析失败' : '解析中'),
    recommendationLabel: job.recommendation_label || '',
    recommendationText: job.recommendation_text || '',
    recommendationTone,
    recommendationReason: job.recommendation_reason || '',
    recommendationGaps: job.recommendation_gaps || [],
  }
}
