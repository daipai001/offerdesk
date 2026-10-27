// 岗位详情：展示解析后的字段、要求项和 JD 原文。
// 支持人工修正字段、重新解析、增删改要求项，以及记录投递。
const { request, getTokens, clearTokens } = require('../../utils/request')

const PARSE_TEXT = { PENDING: '待解析', PARSING: '解析中', PARSED: '已解析', FAILED: '解析失败' }
const PARSE_TONE = { PENDING: 'orange', PARSING: 'orange', PARSED: 'green', FAILED: 'red' }
const DECISION_TEXT = { STASHED: '暂存岗', APPLIED: '已投', ABANDONED: '已放弃' }
const REQ_TYPE_TEXT = { SKILL: '技能', EXPERIENCE: '经验', EDUCATION: '学历', OTHER: '其他' }
const REQ_TYPE_CLASS = { SKILL: 'blue', EXPERIENCE: 'orange', EDUCATION: 'green', OTHER: 'neutral' }

const FAMILY_VALUES = ['TECH', 'PRODUCT', 'DESIGN', 'OPERATION', 'SALES', 'DATA', 'OTHER']
const FAMILY_LABELS = ['技术', '产品', '设计', '运营', '销售/市场', '数据', '其他']
const ABANDON_REASONS = [
  { label: '岗位不匹配', value: 'MISMATCH' },
  { label: '城市不合适', value: 'LOCATION' },
  { label: '薪资不合适', value: 'SALARY' },
  { label: '岗位已关闭', value: 'CLOSED' },
  { label: '其他', value: 'OTHER' },
]

function formatDate(value) {
  const matched = String(value || '').match(/^(\d{4})-(\d{2})-(\d{2})/)
  if (!matched) return ''
  return `${Number(matched[1])} 年 ${Number(matched[2])} 月 ${Number(matched[3])} 日`
}

function percent(value) {
  if (value === null || value === undefined) return ''
  return `${Math.round(Number(value) * 100)}%`
}

function decorateRequirement(item) {
  return {
    id: item.id,
    content: item.content,
    typeText: REQ_TYPE_TEXT[item.req_type] || item.req_type,
    typeClass: REQ_TYPE_CLASS[item.req_type] || 'neutral',
    weightText: Number(item.weight) === 3 ? '必须' : '加分',
    weightClass: Number(item.weight) === 3 ? 'required' : 'bonus',
    confidenceText: percent(item.confidence),
    sourceStart: item.source_start,
  }
}

Page({
  data: {
    id: '',
    loading: true,
    error: '',
    // 解析字段
    company: '',
    title: '',
    city: '',
    salary: '',
    familyValue: 'OTHER', // 提交给后端的岗位族枚举
    familyText: '其他', // 展示用中文
    decision: '',
    decisionText: '',
    abandonReasons: ABANDON_REASONS,
    abandoning: false,
    parseStatusText: '',
    parseTone: 'orange',
    confidenceText: '',
    deadlineText: '',
    deadlineValue: '', // yyyy-MM-dd，用于日期选择器
    jdRaw: '',
    jdPreview: '', // 未展开时的截断文本
    jdExpanded: false,
    requirements: [],
    version: 1, // 乐观锁版本
    applicationId: '',
    latestReport: null,
    generating: false,
    // 字段编辑弹层
    familyLabels: FAMILY_LABELS,
    editVisible: false,
    editForm: { company: '', title: '', city: '', salary: '', deadline: '', familyIndex: 6, familyLabel: '其他' },
    saving: false,
    // 要求项编辑弹层
    reqVisible: false,
    reqEditingId: '',
    reqContent: '',
    reqSaving: false,
    // 要求项拆分 / 合并选择弹层
    reqSelectVisible: false,
    reqSelectMode: 'SPLIT',
    reqSelectItems: [],
    reqSelectedIds: [],
  },

  onLoad(options) {
    this.setData({ id: options.id || '' })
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
    const id = this.data.id
    if (!id) {
      this.setData({ loading: false, error: '岗位不存在' })
      return Promise.resolve()
    }
    this.setData({ loading: true, error: '' })
    return request(`/jobs/${id}`)
      .then(data => {
        const familyValue = data.job_family || 'OTHER'
        const familyIndex = Math.max(0, FAMILY_VALUES.indexOf(familyValue))
        const jdRaw = data.jd_raw || ''
        this.setData({
          company: data.company || '未命名公司',
          title: data.title || '待解析岗位',
          city: data.city || '',
          salary: data.salary_range || '',
          familyValue,
          familyText: FAMILY_LABELS[familyIndex],
          decision: data.decision || '',
          decisionText: DECISION_TEXT[data.decision] || data.decision || '',
          parseStatusText: PARSE_TEXT[data.parse_status] || data.parse_status,
          parseTone: PARSE_TONE[data.parse_status] || 'neutral',
          confidenceText: percent(data.parse_confidence),
          deadlineText: formatDate(data.deadline),
          deadlineValue: data.deadline ? String(data.deadline).slice(0, 10) : '',
          jdRaw,
          jdPreview: jdRaw.length > 300 ? `${jdRaw.slice(0, 300)}…` : jdRaw,
          requirements: (data.requirements || []).map(decorateRequirement),
          version: data.version || 1,
          applicationId: data.application_id || '',
          latestReport: data.latest_report || null,
          loading: false,
        })
      })
      .catch(err => {
        this.setData({ loading: false })
        if (err.status === 401) {
          clearTokens()
          wx.reLaunch({ url: '/pages/login/index' })
          return
        }
        this.setData({ error: err.message || '岗位加载失败' })
      })
  },

  toggleJd() {
    this.setData({ jdExpanded: !this.data.jdExpanded })
  },

  openEdit() {
    const familyIndex = Math.max(0, FAMILY_VALUES.indexOf(this.data.familyValue))
    this.setData({
      editVisible: true,
      editForm: {
        company: this.data.company === '未命名公司' ? '' : this.data.company,
        title: this.data.title === '待解析岗位' ? '' : this.data.title,
        city: this.data.city,
        salary: this.data.salary,
        deadline: this.data.deadlineValue,
        familyIndex,
        familyLabel: FAMILY_LABELS[familyIndex],
      },
    })
  },

  closeEdit() {
    if (this.data.saving) return
    this.setData({ editVisible: false })
  },

  onEditInput(event) {
    const field = event.currentTarget.dataset.field
    this.setData({ [`editForm.${field}`]: event.detail.value })
  },

  onDeadlineChange(event) {
    this.setData({ 'editForm.deadline': event.detail.value })
  },

  onFamilyChange(event) {
    const familyIndex = Number(event.detail.value)
    this.setData({
      'editForm.familyIndex': familyIndex,
      'editForm.familyLabel': FAMILY_LABELS[familyIndex],
    })
  },

  saveEdit() {
    if (this.data.saving) return
    const form = this.data.editForm
    this.setData({ saving: true })
    const payload = {
      company: form.company,
      title: form.title,
      city: form.city,
      salary_range: form.salary,
      job_family: FAMILY_VALUES[form.familyIndex],
      version: this.data.version,
    }
    if (form.deadline) {
      payload.deadline = `${form.deadline}T23:59:59+08:00`
    }
    request(`/jobs/${this.data.id}`, { method: 'PATCH', data: payload })
      .then(() => {
        this.setData({ editVisible: false, saving: false })
        wx.showToast({ title: '已保存', icon: 'success' })
        this.load()
      })
      .catch(err => {
        this.setData({ saving: false })
        if (err.code === 40903) {
          wx.showToast({ title: '内容已变化，正在刷新', icon: 'none' })
          this.load()
          return
        }
        wx.showToast({ title: err.message || '保存失败', icon: 'none' })
      })
  },

  reparse() {
    wx.showModal({
      title: '重新解析',
      content: '会覆盖当前要求项和人工修改。已配置 AI 时优先用 AI 抽取，否则自动回退规则解析。',
      success: res => {
        if (!res.confirm) return
        request(`/jobs/${this.data.id}/parse`, {
          method: 'POST',
          data: { force: true, engine: 'AUTO' },
        })
          .then(data => {
            const message = data.parse_status === 'PARSED' ? '解析完成' : '解析失败，原文已保留'
            wx.showToast({ title: message, icon: data.parse_status === 'PARSED' ? 'success' : 'none' })
            this.load()
          })
          .catch(err => wx.showToast({ title: err.message || '解析失败', icon: 'none' }))
      },
    })
  },

  /** 生成匹配报告；没有能力或要求项时引导到对应页面。 */
  generateReport() {
    if (this.data.generating) return
    this.setData({ generating: true })
    request(`/jobs/${this.data.id}/match`, {
      method: 'POST',
      data: { engine: 'RULE' },
    })
      .then(report => {
        this.setData({ generating: false })
        this.load()
        wx.navigateTo({ url: `/pages/report/index?id=${report.id}` })
      })
      .catch(err => {
        this.setData({ generating: false })
        if (err.status === 401) {
          clearTokens()
          wx.reLaunch({ url: '/pages/login/index' })
          return
        }
        if (err.code === 40001) {
          const goResume = /能力|简历版本/.test(err.message || '')
          wx.showModal({
            title: goResume ? '先补充能力库' : '先确认要求项',
            content: err.message || '当前还不能生成报告',
            confirmText: goResume ? '去能力库' : '知道了',
            cancelText: '稍后',
            success: res => {
              if (res.confirm && goResume) {
                wx.navigateTo({ url: '/pages/resume/index' })
              }
            },
          })
          return
        }
        wx.showToast({ title: err.message || '生成失败', icon: 'none' })
      })
  },

  openReport() {
    if (!this.data.latestReport) return
    wx.navigateTo({ url: `/pages/report/index?id=${this.data.latestReport.id}` })
  },

  recordApplication() {
    if (this.data.applicationId) {
      wx.navigateTo({ url: `/pages/application-detail/index?id=${this.data.applicationId}` })
      return
    }
    const channels = ['BOSS', 'OFFICIAL', 'REFERRAL', 'GROUP', 'OTHER']
    wx.showActionSheet({
      itemList: ['BOSS 直聘', '公司官网', '内推', '求职群', '其他'],
      success: res => {
        request('/applications', {
          method: 'POST',
          data: {
            job_id: this.data.id,
            application_channel: channels[res.tapIndex],
            report_id: this.data.latestReport ? this.data.latestReport.id : undefined,
          },
        })
          .then(application => {
            wx.showToast({ title: '已记录投递', icon: 'success' })
            wx.navigateTo({ url: `/pages/application-detail/index?id=${application.id}` })
          })
          .catch(err => {
            const message = err.code === 40902 ? '该岗位已有投递' : err.message || '记录失败'
            wx.showToast({ title: message, icon: 'none' })
          })
      },
    })
  },

  /** 放弃岗位：已投岗会同时撤销进行中的投递，保留历史事件。 */
  abandonJob() {
    if (this.data.abandoning || this.data.decision === 'ABANDONED') return
    wx.showActionSheet({
      itemList: ABANDON_REASONS.map(item => item.label),
      success: res => {
        const reason = ABANDON_REASONS[res.tapIndex].value
        wx.showModal({
          title: '放弃这个岗位？',
          content: this.data.applicationId
            ? '会同时撤销当前进行中的投递，并取消相关待办；历史记录仍会保留。'
            : '放弃后会进入“放弃岗”，不再出现在待办和进行中的岗位里。',
          confirmText: '放弃',
          confirmColor: '#a83b35',
          success: confirm => {
            if (!confirm.confirm) return
            this.setData({ abandoning: true })
            request(`/jobs/${this.data.id}/abandon`, {
              method: 'POST',
              data: { reason },
            })
              .then(() => {
                this.setData({ abandoning: false })
                wx.showToast({ title: '已放弃岗位', icon: 'success' })
                this.load()
              })
              .catch(err => {
                this.setData({ abandoning: false })
                if (err.status === 401) {
                  clearTokens()
                  wx.reLaunch({ url: '/pages/login/index' })
                  return
                }
                wx.showToast({ title: err.message || '放弃失败', icon: 'none' })
              })
          },
        })
      },
    })
  },

  /** 拆分 / 合并：先选模式，再在弹层里选择具体要求项。 */
  splitMerge() {
    if (!this.data.requirements.length) {
      wx.showToast({ title: '还没有要求项', icon: 'none' })
      return
    }
    wx.showActionSheet({
      itemList: ['拆分单条', '合并多条'],
      success: res => this.openRequirementSelect(res.tapIndex === 0 ? 'SPLIT' : 'MERGE'),
    })
  },

  openRequirementSelect(mode) {
    if (mode === 'MERGE' && this.data.requirements.length < 2) {
      wx.showToast({ title: '至少需要 2 条要求项', icon: 'none' })
      return
    }
    const items = this.data.requirements.map(item => Object.assign({}, item, { checked: false }))
    this.setData({
      reqSelectVisible: true,
      reqSelectMode: mode,
      reqSelectItems: items,
      reqSelectedIds: [],
    })
  },

  closeRequirementSelect() {
    this.setData({ reqSelectVisible: false, reqSelectedIds: [], reqSelectItems: [] })
  },

  toggleRequirementSelect(event) {
    const index = Number(event.currentTarget.dataset.index)
    const items = this.data.reqSelectItems.slice()
    const item = items[index]
    if (!item) return

    if (this.data.reqSelectMode === 'SPLIT') {
      // 拆分只能选一条，用单选语义。
      items.forEach((row, rowIndex) => {
        row.checked = rowIndex === index
      })
      this.setData({ reqSelectItems: items, reqSelectedIds: [item.id] })
      return
    }

    item.checked = !item.checked
    this.setData({
      reqSelectItems: items,
      reqSelectedIds: items.filter(row => row.checked).map(row => row.id),
    })
  },

  confirmRequirementSelect() {
    const ids = this.data.reqSelectedIds
    if (this.data.reqSelectMode === 'SPLIT') {
      if (ids.length !== 1) {
        wx.showToast({ title: '请选择一条要求项', icon: 'none' })
        return
      }
      this.applyRequirementOps([{ op: 'SPLIT', id: ids[0] }], '已拆分')
      return
    }
    if (ids.length < 2) {
      wx.showToast({ title: '至少选择 2 条', icon: 'none' })
      return
    }
    this.applyRequirementOps([{ op: 'MERGE', merge_ids: ids }], '已合并')
  },

  openAddRequirement() {
    this.setData({ reqVisible: true, reqEditingId: '', reqContent: '' })
  },

  closeRequirement() {
    if (this.data.reqSaving) return
    this.setData({ reqVisible: false })
  },

  onRequirementInput(event) {
    this.setData({ reqContent: event.detail.value })
  },

  handleRequirementTap(event) {
    const requirement = this.data.requirements[event.currentTarget.dataset.index]
    if (!requirement) return
    wx.showActionSheet({
      itemList: ['编辑内容', '删除'],
      success: res => {
        if (res.tapIndex === 0) {
          this.setData({ reqVisible: true, reqEditingId: requirement.id, reqContent: requirement.content })
          return
        }
        this.deleteRequirement(requirement.id)
      },
    })
  },

  deleteRequirement(id) {
    wx.showModal({
      title: '删除要求项',
      content: '删除后需要重新解析或手动添加。',
      success: res => {
        if (!res.confirm) return
        this.applyRequirementOps([{ op: 'DELETE', id }], '已删除')
      },
    })
  },

  saveRequirement() {
    const content = (this.data.reqContent || '').trim()
    if (!content) {
      wx.showToast({ title: '要求项不能为空', icon: 'none' })
      return
    }
    if (this.data.reqSaving) return
    this.setData({ reqSaving: true })
    const op = this.data.reqEditingId
      ? { op: 'UPDATE', id: this.data.reqEditingId, content }
      : { op: 'ADD', content }
    this.applyRequirementOps([op], '已保存')
  },

  applyRequirementOps(ops, successText) {
    request(`/jobs/${this.data.id}/requirements`, {
      method: 'PATCH',
      data: { version: this.data.version, ops },
    })
      .then(() => {
        this.setData({
          reqSaving: false,
          reqVisible: false,
          reqSelectVisible: false,
          reqSelectedIds: [],
          reqSelectItems: [],
        })
        wx.showToast({ title: successText || '已保存', icon: 'success' })
        this.load()
      })
      .catch(err => {
        this.setData({ reqSaving: false })
        if (err.code === 40903) {
          wx.showToast({ title: '内容已变化，正在刷新', icon: 'none' })
          this.load()
          return
        }
        wx.showToast({ title: err.message || '操作失败', icon: 'none' })
      })
  },
})
