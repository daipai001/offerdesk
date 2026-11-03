// 岗位详情：展示解析后的字段、要求项和 JD 原文。
// 支持人工修正字段、重新解析、增删改要求项、切换岗位归属，以及记录投递。
const { request, getTokens, clearTokens } = require('../../utils/request')
const { getContentTop } = require('../../utils/layout')
const { track } = require('../../utils/track')

const PARSE_TEXT = { PENDING: '待解析', PARSING: '解析中', PARSED: '已解析', FAILED: '解析失败' }
const PARSE_TONE = { PENDING: 'orange', PARSING: 'orange', PARSED: 'green', FAILED: 'red' }
const DECISION_TEXT = { STASHED: '暂存岗', APPLIED: '已投岗', ABANDONED: '已放弃' }
const DECISION_TONE = { STASHED: 'neutral', APPLIED: 'green', ABANDONED: 'red' }
const APPLICATION_TEXT = {
  APPLIED: '已投',
  VIEWED: '已查看',
  ASSESSMENT: '测评',
  TECH1: '一面',
  TECH2: '二面',
  HR: 'HR 面',
  OFFER: 'Offer',
  ACCEPTED: '已接受',
  DECLINED: '已拒绝 Offer',
  REJECTED: '已拒',
  WITHDRAWN: '已撤回',
  NO_RESPONSE: '无响应',
}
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
  const soft = !!item.soft
  return {
    id: item.id,
    content: item.content,
    typeText: REQ_TYPE_TEXT[item.req_type] || item.req_type,
    typeClass: REQ_TYPE_CLASS[item.req_type] || 'neutral',
    weightText: soft ? '软性' : (Number(item.weight) === 3 ? '必须' : '加分'),
    weightClass: soft ? 'bonus' : (Number(item.weight) === 3 ? 'required' : 'bonus'),
    confidenceText: percent(item.confidence),
    sourceStart: item.source_start,
  }
}

function decisionHint(decision, applicationStatus) {
  if (decision === 'STASHED') {
    return '先留在岗位库；补好简历、看完匹配报告再决定投不投。'
  }
  if (decision === 'APPLIED') {
    const statusText = APPLICATION_TEXT[applicationStatus]
    return statusText
      ? `投递进度：${statusText}；后续在投递详情里推进。`
      : '已记录投递，可在投递台账里跟进进度。'
  }
  if (decision === 'ABANDONED') {
    return '已归档到放弃岗；点「暂存岗」可以恢复跟进。'
  }
  return '还没有设置岗位状态。'
}

Page({
  data: {
    id: '',
    contentTop: 64,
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
    decisionTone: 'neutral',
    statusHint: '',
    statusSaving: false,
    applicationStatus: '',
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
    capabilities: [],
    version: 1, // 乐观锁版本
    applicationId: '',
    latestReport: null,
    generating: false,
    recording: false,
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
    this.setData({ id: options.id || '', contentTop: getContentTop() })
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
          decisionTone: DECISION_TONE[data.decision] || 'neutral',
          applicationStatus: data.application_status || '',
          statusHint: decisionHint(data.decision, data.application_status),
          parseStatusText: PARSE_TEXT[data.parse_status] || data.parse_status,
          parseTone: PARSE_TONE[data.parse_status] || 'neutral',
          parseEngineSuffix: data.parse_engine === 'AI' ? ' · 外部 AI'
            : (data.parse_engine === 'RULE' ? ' · 本地规则' : ''),
          confidenceText: percent(data.parse_confidence),
          deadlineText: formatDate(data.deadline),
          deadlineValue: data.deadline ? String(data.deadline).slice(0, 10) : '',
          jdRaw,
          jdPreview: jdRaw.length > 300 ? `${jdRaw.slice(0, 300)}…` : jdRaw,
          requirements: (data.requirements || []).map(decorateRequirement),
          capabilities: (data.capabilities || []).map(item => ({
            code: item.code,
            name: item.name,
            importance: item.importance,
            importanceText: item.importance === 3 ? '必须' : '加分',
            importanceClass: item.importance === 3 ? 'required' : 'bonus',
            confidence: item.confidence,
            requirementContent: item.requirement_content || '',
          })),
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

  goBack() {
    const pages = getCurrentPages()
    if (pages.length > 1) {
      wx.navigateBack()
      return
    }
    wx.switchTab({ url: '/pages/today/index' })
  },

  /** 点岗位状态：暂存 / 已投 / 放弃走不同的确认与副作用。 */
  onStatusTap(event) {
    const target = event.currentTarget.dataset.decision
    if (!target || target === this.data.decision
      || this.data.statusSaving || this.data.abandoning || this.data.recording) return
    if (target === 'ABANDONED') {
      this.abandonJob()
      return
    }
    if (target === 'STASHED') {
      this.askStash()
      return
    }
    this.askApply()
  },

  askStash() {
    if (this.data.statusSaving || this.data.abandoning || this.data.recording) return
    if (this.data.applicationStatus === 'OFFER') {
      wx.showModal({
        title: 'Offer 阶段不能转暂存',
        content: '这条投递已经进入 Offer 阶段，建议直接在投递台账处理，或把岗位改为放弃岗。',
        showCancel: false,
      })
      return
    }
    const applicationFinished = ['WITHDRAWN', 'REJECTED', 'DECLINED', 'ACCEPTED']
      .includes(this.data.applicationStatus)
    const message = this.data.decision === 'ABANDONED'
      ? '会恢复到暂存岗，重新出现在岗位库和待办里。'
      : this.data.applicationId
        ? applicationFinished
          ? '这条投递已经结束，转为暂存不会影响历史记录。'
          : '会撤回当前进行中的投递，历史事件仍会保留；之后还能重新记为已投。'
        : '会回到暂存岗，先留在岗位库。'
    wx.showModal({
      title: this.data.decision === 'ABANDONED' ? '恢复为暂存岗？' : '改为暂存岗？',
      content: message,
      confirmText: '确认切换',
      success: res => {
        if (!res.confirm) return
        this.changeDecision('STASHED')
      },
    })
  },

  askApply() {
    if (this.data.statusSaving || this.data.abandoning || this.data.recording) return
    if (['REJECTED', 'DECLINED', 'ACCEPTED'].includes(this.data.applicationStatus)) {
      wx.showModal({
        title: '不能改回已投岗',
        content: '这条投递已经结束，不能再改回进行中；可以把它留在放弃岗，或转回暂存岗。',
        showCancel: false,
      })
      return
    }
    if (this.data.applicationId) {
      const message = this.data.applicationStatus === 'WITHDRAWN'
        ? '会重新启用这条已撤回的投递，之后可以继续在投递台账里跟进。'
        : '这个岗位已有投递记录，会继续按已投岗跟进。'
      wx.showModal({
        title: '改为已投岗？',
        content: message,
        confirmText: '确认切换',
        success: res => {
          if (res.confirm) this.changeDecision('APPLIED')
        },
      })
      return
    }
    // 没有投递记录时复用「记录投递」流程：选择简历版本和投递渠道后再落库。
    if (this.data.decision === 'ABANDONED') {
      wx.showModal({
        title: '恢复并记为已投岗？',
        content: '会从放弃岗恢复这条岗位，并新建一条投递记录。',
        confirmText: '继续',
        success: res => {
          if (res.confirm) this.startApplicationFlow(true)
        },
      })
      return
    }
    this.startApplicationFlow(true)
  },

  changeDecision(decision, channel) {
    if (this.data.statusSaving || this.data.abandoning || this.data.recording) return
    this.setData({ statusSaving: true })
    const payload = { decision, note: '岗位详情里调整状态' }
    if (channel) payload.channel = channel
    request(`/jobs/${this.data.id}/decision`, { method: 'PATCH', data: payload })
      .then(() => {
        this.setData({ statusSaving: false })
        wx.showToast({
          title: decision === 'APPLIED' ? '已改为已投岗' : '已改为暂存岗',
          icon: 'success',
        })
        this.load()
      })
      .catch(err => {
        this.setData({ statusSaving: false })
        if (err.status === 401) {
          clearTokens()
          wx.reLaunch({ url: '/pages/login/index' })
          return
        }
        wx.showToast({ title: err.message || '状态切换失败', icon: 'none' })
      })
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
        track('REPORT_GENERATE', { jobId: this.data.id, source: 'JOB_DETAIL' })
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
    this.startApplicationFlow(false)
  },

  /**
   * 记录投递的共用流程。stay=true 时留在详情页刷新状态，
   * 用于点「已投岗」直接切换；点「记录投递」按钮则进入投递详情。
   */
  startApplicationFlow(stay) {
    if (this.data.applicationId) {
      wx.navigateTo({ url: `/pages/application-detail/index?id=${this.data.applicationId}` })
      return
    }
    if (this.data.recording) return
    this.loadResumeOptions()
      .then(options => {
        if (!options.length) {
          wx.showModal({
            title: '还没有可用简历',
            content: '请先在能力库添加能力并生成版本，再回来记录投递。',
            confirmText: '去能力库',
            success: res => {
              if (res.confirm) wx.navigateTo({ url: '/pages/resume/index' })
            },
          })
          return
        }
        const proceed = option => this.chooseApplicationChannel(option, stay)
        if (options.length === 1) {
          proceed(options[0])
          return
        }
        wx.showActionSheet({
          itemList: options.map(option => option.label),
          success: res => {
            const option = options[res.tapIndex]
            if (option) proceed(option)
          },
        })
      })
      .catch(err => {
        if (err.status === 401) {
          clearTokens()
          wx.reLaunch({ url: '/pages/login/index' })
          return
        }
        wx.showToast({ title: err.message || '读取简历失败', icon: 'none' })
      })
  },

  /** 读取当前用户的简历和默认版本，供记录投递时选择。 */
  loadResumeOptions() {
    return request('/resume').then(data => {
      const latest = this.data.latestReport || null
      const resumes = Array.isArray(data.resumes) ? data.resumes : []
      return resumes
        .map(resume => {
          const useReport = latest
            && latest.resume_id === resume.id
            && latest.resume_version_id
          const versionId = useReport ? latest.resume_version_id : resume.default_version_id
          if (!versionId) return null
          const versionName = useReport
            ? (latest.resume_version_name || '已建版本')
            : (resume.default_version_name || '默认版本')
          return {
            resumeId: resume.id,
            resumeName: resume.name,
            versionId,
            versionName,
            reportId: useReport ? latest.id : '',
            label: `${resume.name} · ${versionName}${useReport ? '（有匹配报告）' : ''}`,
          }
        })
        .filter(Boolean)
    })
  },

  chooseApplicationChannel(option, stay) {
    const channels = ['BOSS', 'OFFICIAL', 'REFERRAL', 'GROUP', 'OTHER']
    wx.showActionSheet({
      itemList: ['BOSS 直聘', '公司官网', '内推', '求职群', '其他'],
      success: res => {
        this.setData({ recording: true })
        request('/applications', {
          method: 'POST',
          data: {
            job_id: this.data.id,
            application_channel: channels[res.tapIndex],
            resume_version_id: option.versionId,
            report_id: option.reportId || undefined,
          },
        })
          .then(application => {
            this.setData({ recording: false })
            wx.showToast({ title: `已用「${option.resumeName}」记录投递`, icon: 'none' })
            if (stay) {
              this.load()
              return
            }
            wx.navigateTo({ url: `/pages/application-detail/index?id=${application.id}` })
          })
          .catch(err => {
            this.setData({ recording: false })
            if (err.status === 401) {
              clearTokens()
              wx.reLaunch({ url: '/pages/login/index' })
              return
            }
            const message = err.code === 40902 ? '该岗位已有投递' : err.message || '记录失败'
            wx.showToast({ title: message, icon: 'none' })
          })
      },
    })
  },

  /** 删除没有投递记录的岗位；有投递时由后端拒绝，避免破坏时间线。 */
  deleteJob() {
    if (this.data.applicationId) return
    wx.showModal({
      title: '删除这个岗位？',
      content: '岗位、JD 和要求项会被删除，且不能恢复。有投递记录的岗位不能直接删除。',
      confirmText: '删除',
      confirmColor: '#a83b35',
      success: res => {
        if (!res.confirm) return
        request(`/jobs/${this.data.id}`, { method: 'DELETE' })
          .then(() => {
            wx.showToast({ title: '已删除岗位', icon: 'success' })
            setTimeout(() => this.goBack(), 400)
          })
          .catch(err => {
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
