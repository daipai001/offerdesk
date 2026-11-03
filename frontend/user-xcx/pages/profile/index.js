// 用户画像：结构化匹配字段 + 能力库技能聚合。
// 目标岗位族从职业大类里选，职级由经验年限自动判断，避免用户手填难对齐的口径。
const { request, getTokens, clearTokens } = require('../../utils/request')
const { getContentTop } = require('../../utils/layout')

const DEGREES = [
  { key: '', label: '未填写' },
  { key: 'ASSOCIATE', label: '大专' },
  { key: 'BACHELOR', label: '本科' },
  { key: 'MASTER', label: '硕士' },
  { key: 'DOCTOR', label: '博士' },
]

const SENIORITY_LABELS = {
  JUNIOR: '初级',
  MID: '中级',
  SENIOR: '高级',
  LEAD: '负责人',
}

const COMMON_CITIES = ['广州', '深圳', '上海', '北京', '杭州', '成都', '武汉', '南京', '苏州', '西安']
const SALARY_PRESETS = ['15-25K', '20-35K', '25-40K', '30-50K', '面议']
const MAX_TARGET_FAMILIES = 3
// 方向目录接口不可用时仍能选大类；名称与 career_directions 保持一致，保存后后端按名称匹配。
const FALLBACK_FAMILIES = [
  { code: 'TECH', name: '技术研发', directions: [] },
  { code: 'PRODUCT_DESIGN', name: '产品与设计', directions: [] },
  { code: 'OPERATIONS', name: '运营', directions: [] },
  { code: 'MARKETING_SALES', name: '市场与销售', directions: [] },
  { code: 'CORPORATE', name: '职能支持', directions: [] },
  { code: 'SUPPLY_CHAIN', name: '供应链与制造', directions: [] },
  { code: 'EDUCATION_HEALTH', name: '教育与医疗', directions: [] },
  { code: 'FINANCE', name: '金融与投资', directions: [] },
  { code: 'OTHER', name: '其他与待归类', directions: [] },
]

function splitList(text) {
  return (text || '')
    .split(/[,，、;；\s]+/)
    .map(item => item.trim())
    .filter(Boolean)
}

function inferSeniority(years) {
  if (years === null || years === undefined || years === '') return ''
  const value = Number(years)
  if (!Number.isFinite(value) || value < 0) return ''
  if (value < 2) return 'JUNIOR'
  if (value < 5) return 'MID'
  if (value < 9) return 'SENIOR'
  return 'LEAD'
}

function seniorityText(value) {
  return SENIORITY_LABELS[value] || '未判断'
}

function cityOptionsOf(text) {
  const selected = splitList(text)
  return COMMON_CITIES.map(name => ({
    name,
    selected: selected.includes(name),
  }))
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
      interviewRateText: '—',
      offerRateText: '—',
      rateMeasured: false,
      rateHint: '样本不足（0/10）：累计 10 条投递后才显示比率与置信区间。',
      familySampleEnough: false,
      top_families: [],
    },
    skills: [],
    familyCatalog: [],
    familyOptions: [],
    customFamilies: [],
    selectedFamilyCount: 0,
    cityOptions: cityOptionsOf(''),
    salaryPresets: SALARY_PRESETS,
    inferredSeniority: '',
    inferredSeniorityText: '未判断',
    form: {
      yearsExperience: '',
      targetCities: '',
      expectedSalary: '',
    },
    degreeLabels: DEGREES.map(item => item.label),
    degreeIndex: 0,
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
    return Promise.all([
      request('/me/user-profile'),
      request('/career/directions').catch(() => null),
    ])
      .then(([data, tree]) => {
        const catalog = tree && tree.families && tree.families.length
        const familyCatalog = catalog ? tree.families : (this.data.familyCatalog.length
          ? this.data.familyCatalog : FALLBACK_FAMILIES)
        this.setData({ familyCatalog })
        this.apply(data, familyCatalog)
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

  apply(data, familyCatalog) {
    const profile = data || {}
    const families = familyCatalog || this.data.familyCatalog || []
    const degreeIndex = Math.max(0, DEGREES.findIndex(item => item.key === (profile.highest_degree || '')))
    const targetFamilies = profile.target_families || []
    const selectedCodes = []
    const customFamilies = []
    targetFamilies.forEach(value => {
      const match = families.find(family => family.code === value
        || family.name === value
        || family.name.indexOf(value) >= 0
        || value.indexOf(family.name) >= 0
        || (family.directions || []).some(direction => direction.name === value
          || direction.name.indexOf(value) >= 0
          || value.indexOf(direction.name) >= 0))
      if (match) {
        if (!selectedCodes.includes(match.code)) selectedCodes.push(match.code)
      } else {
        customFamilies.push(value)
      }
    })
    const familyOptions = families.map(family => ({
      code: family.code,
      name: family.name,
      directionCount: (family.directions || []).length,
      selected: selectedCodes.includes(family.code),
    }))
    const yearsText = profile.years_experience == null ? '' : String(profile.years_experience)
    const inferred = inferSeniority(yearsText)
    this.setData({
      stats: profile.stats || { resume_items: 0, skill_count: 0, applications: 0, interviews: 0 },
      behavior: this.decorateBehavior(profile.behavior || {}),
      skills: profile.skills || [],
      degreeIndex,
      familyOptions,
      customFamilies,
      selectedFamilyCount: familyOptions.filter(item => item.selected).length + customFamilies.length,
      inferredSeniority: inferred,
      inferredSeniorityText: seniorityText(inferred),
      cityOptions: cityOptionsOf((profile.target_cities || []).join('、')),
      form: {
        yearsExperience: yearsText,
        targetCities: (profile.target_cities || []).join('、'),
        expectedSalary: profile.expected_salary || '',
      },
    })
  },

  decorateBehavior(raw) {
    const behavior = Object.assign({}, raw)
    const matured = Number(behavior.matured_applications) || 0
    const enough = matured >= 10
    // 样本不足时不把「样本不足」当成数值塞进大数字位：改用占位符 + 一行说明
    behavior.rateMeasured = enough
    behavior.interviewRateText = enough ? `${Number(behavior.interview_rate) || 0}%` : '—'
    behavior.offerRateText = enough ? `${Number(behavior.offer_rate) || 0}%` : '—'
    behavior.rateHint = enough
      ? `样本 ${matured} 条 · 面试 95% CI ${behavior.interview_rate_low || 0}-${behavior.interview_rate_high || 0}%`
        + ` · Offer 95% CI ${behavior.offer_rate_low || 0}-${behavior.offer_rate_high || 0}%`
      : `样本不足（${matured}/10）：累计 10 条投递后才显示比率与置信区间。`
    behavior.familySampleEnough = (Number(behavior.applications) || 0) >= 10
    return behavior
  },

  onFieldInput(event) {
    const field = event.currentTarget.dataset.field
    const value = event.detail.value
    this.setData({ [`form.${field}`]: value }, () => {
      if (field === 'yearsExperience') this.refreshSeniority()
      if (field === 'targetCities') this.setData({ cityOptions: cityOptionsOf(value) })
    })
  },

  refreshSeniority() {
    const inferred = inferSeniority(this.data.form.yearsExperience)
    this.setData({
      inferredSeniority: inferred,
      inferredSeniorityText: seniorityText(inferred),
    })
  },

  onDegreeChange(event) {
    this.setData({ degreeIndex: Number(event.detail.value) })
  },

  toggleCity(event) {
    const name = event.currentTarget.dataset.city
    if (!name) return
    const selected = this.data.cityOptions.filter(item => item.selected).map(item => item.name)
    let next
    if (selected.includes(name)) {
      next = selected.filter(item => item !== name)
    } else {
      if (selected.length >= 5) {
        wx.showToast({ title: '目标城市最多选 5 个', icon: 'none' })
        return
      }
      next = selected.concat(name)
    }
    const text = next.join('、')
    this.setData({
      'form.targetCities': text,
      cityOptions: cityOptionsOf(text),
    })
  },

  toggleSalary(event) {
    const value = event.currentTarget.dataset.value
    if (!value) return
    this.setData({
      'form.expectedSalary': this.data.form.expectedSalary === value ? '' : value,
    })
  },

  toggleTargetFamily(event) {
    const code = event.currentTarget.dataset.code
    const options = this.data.familyOptions
    const target = options.find(item => item.code === code)
    if (!target) return
    const selectedCount = options.filter(item => item.selected).length
      + this.data.customFamilies.length
    if (!target.selected && selectedCount >= MAX_TARGET_FAMILIES) {
      wx.showToast({ title: `目标岗位族最多选 ${MAX_TARGET_FAMILIES} 个`, icon: 'none' })
      return
    }
    const familyOptions = options.map(item => item.code === code
      ? { ...item, selected: !item.selected }
      : item)
    this.setData({
      familyOptions,
      selectedFamilyCount: familyOptions.filter(item => item.selected).length
        + this.data.customFamilies.length,
    })
  },

  removeCustomFamily(event) {
    const name = event.currentTarget.dataset.name
    const customFamilies = this.data.customFamilies.filter(item => item !== name)
    this.setData({
      customFamilies,
      selectedFamilyCount: this.data.familyOptions.filter(item => item.selected).length
        + customFamilies.length,
    })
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

    const targetFamilies = this.data.familyOptions
      .filter(item => item.selected)
      .map(item => item.name)
      .concat(this.data.customFamilies)
    const inferred = inferSeniority(yearsText)
    const seniority = inferred || null
    const clearSeniority = !inferred

    this.setData({ saving: true })
    request('/me/user-profile', {
      method: 'PATCH',
      data: {
        years_experience: years,
        highest_degree: DEGREES[this.data.degreeIndex].key || null,
        target_cities: splitList(form.targetCities),
        expected_salary: (form.expectedSalary || '').trim(),
        target_families: targetFamilies,
        seniority,
        clear_years_experience: !yearsText,
        clear_highest_degree: this.data.degreeIndex === 0,
        clear_seniority: clearSeniority,
      },
    })
      .then(data => {
        this.apply(data, this.data.familyCatalog)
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
