// 用户画像：结构化匹配字段 + 能力库技能聚合。数据来自 /me/user-profile。
const { request, getTokens, clearTokens } = require('../../utils/request')
const { getContentTop } = require('../../utils/layout')

const DEGREES = [
  { key: '', label: '未填写' },
  { key: 'ASSOCIATE', label: '大专' },
  { key: 'BACHELOR', label: '本科' },
  { key: 'MASTER', label: '硕士' },
  { key: 'DOCTOR', label: '博士' },
]

const SENIORITIES = [
  { key: '', label: '未填写' },
  { key: 'JUNIOR', label: '初级' },
  { key: 'MID', label: '中级' },
  { key: 'SENIOR', label: '高级' },
  { key: 'LEAD', label: '负责人' },
]

function splitList(text) {
  return (text || '')
    .split(/[,，、;；\s]+/)
    .map(item => item.trim())
    .filter(Boolean)
}

Page({
  data: {
    contentTop: 64,
    loading: true,
    error: '',
    stats: { resume_items: 0, skill_count: 0, applications: 0, interviews: 0 },
    behavior: {
      applications: 0,
      matured_applications: 0,
      interviewed: 0,
      matured_interviewed: 0,
      offers: 0,
      matured_offers: 0,
      rejections: 0,
      withdrawn: 0,
      interview_rate: 0,
      interview_rate_low: 0,
      interview_rate_high: 0,
      offer_rate: 0,
      offer_rate_low: 0,
      offer_rate_high: 0,
      interviewRateText: '样本不足',
      interviewSampleText: '0/0',
      offerRateText: '样本不足',
      offerSampleText: '0/0',
      familySampleEnough: false,
      top_families: [],
    },
    skills: [],
    form: {
      yearsExperience: '',
      targetCities: '',
      expectedSalary: '',
      targetFamilies: '',
    },
    degreeLabels: DEGREES.map(item => item.label),
    seniorityLabels: SENIORITIES.map(item => item.label),
    degreeIndex: 0,
    seniorityIndex: 0,
    saving: false,
  },

  onLoad() {
    this.setData({ contentTop: getContentTop() })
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
    this.setData({ loading: true, error: '' })
    return request('/me/user-profile')
      .then(data => {
        this.apply(data)
        this.setData({ loading: false })
      })
      .catch(err => {
        this.setData({ loading: false })
        if (err.status === 401) {
          clearTokens()
          wx.reLaunch({ url: '/pages/login/index' })
          return
        }
        this.setData({ error: err.message || '画像加载失败' })
      })
  },

  apply(data) {
    const profile = data || {}
    const degreeIndex = Math.max(0, DEGREES.findIndex(item => item.key === (profile.highest_degree || '')))
    const seniorityIndex = Math.max(0,
      SENIORITIES.findIndex(item => item.key === (profile.seniority || '')))
    this.setData({
      stats: profile.stats || { resume_items: 0, skill_count: 0, applications: 0, interviews: 0 },
      behavior: this.decorateBehavior(profile.behavior || {}),
      skills: profile.skills || [],
      degreeIndex,
      seniorityIndex,
      form: {
        yearsExperience: profile.years_experience == null ? '' : String(profile.years_experience),
        targetCities: (profile.target_cities || []).join('、'),
        expectedSalary: profile.expected_salary || '',
        targetFamilies: (profile.target_families || []).join('、'),
      },
    })
  },

  decorateBehavior(raw) {
    const behavior = Object.assign({}, raw)
    const matured = Number(behavior.matured_applications) || 0
    const enough = matured >= 10
    behavior.interviewRateText = enough ? `${Number(behavior.interview_rate) || 0}%` : '样本不足'
    behavior.offerRateText = enough ? `${Number(behavior.offer_rate) || 0}%` : '样本不足'
    behavior.interviewSampleText = enough
      ? `${behavior.matured_interviewed || 0}/${matured} · 95% CI ${behavior.interview_rate_low || 0}-${behavior.interview_rate_high || 0}%`
      : `${behavior.matured_interviewed || 0}/${matured} · 累计 10 条后显示`
    behavior.offerSampleText = enough
      ? `${behavior.matured_offers || 0}/${matured} · 95% CI ${behavior.offer_rate_low || 0}-${behavior.offer_rate_high || 0}%`
      : `${behavior.matured_offers || 0}/${matured} · 累计 10 条后显示`
    behavior.familySampleEnough = (Number(behavior.applications) || 0) >= 10
    return behavior
  },

  onFieldInput(event) {
    const field = event.currentTarget.dataset.field
    this.setData({ [`form.${field}`]: event.detail.value })
  },

  onDegreeChange(event) {
    this.setData({ degreeIndex: Number(event.detail.value) })
  },

  onSeniorityChange(event) {
    this.setData({ seniorityIndex: Number(event.detail.value) })
  },

  save() {
    if (this.data.saving) return
    const form = this.data.form
    const yearsText = (form.yearsExperience || '').trim()
    let years = null
    if (yearsText) {
      const value = Number(yearsText)
      if (!Number.isFinite(value) || value < 0 || value > 60) {
        wx.showToast({ title: '经验年限需在 0-60 之间', icon: 'none' })
        return
      }
      years = value
    }

    this.setData({ saving: true })
    request('/me/user-profile', {
      method: 'PATCH',
      data: {
        years_experience: years,
        highest_degree: DEGREES[this.data.degreeIndex].key || null,
        target_cities: splitList(form.targetCities),
        expected_salary: (form.expectedSalary || '').trim(),
        target_families: splitList(form.targetFamilies),
        seniority: SENIORITIES[this.data.seniorityIndex].key || null,
        clear_years_experience: !yearsText,
        clear_highest_degree: this.data.degreeIndex === 0,
        clear_seniority: this.data.seniorityIndex === 0,
      },
    })
      .then(data => {
        this.apply(data)
        this.setData({ saving: false })
        wx.showToast({ title: '画像已保存', icon: 'success' })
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
    wx.switchTab({ url: '/pages/me/index' })
  },
})
