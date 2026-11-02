// 岗位列表：粘贴 JD 导入，创建后自动解析并进入岗位详情。
// 数据来自 /jobs，筛选直接使用后端 decision 参数；不再使用 mock 数据。
const { request, upload, getTokens, clearTokens } = require('../../utils/request')
const { getContentTop } = require('../../utils/layout')
const ai = require('../../utils/ai')

const DECISION_TEXT = { STASHED: '暂存岗', APPLIED: '已投岗', ABANDONED: '已放弃' }
const DECISION_CLASS = { STASHED: 'neutral', APPLIED: 'green', ABANDONED: 'red' }
const PARSE_TEXT = { PENDING: '待解析', PARSING: '解析中', PARSED: '已解析', FAILED: '解析失败' }
// 岗位只有三种归属：暂存岗（新建默认）、已投岗、放弃岗
const FILTERS = [
  { key: 'ALL', label: '全部', decision: '' },
  { key: 'STASHED', label: '暂存岗', decision: 'STASHED' },
  { key: 'APPLIED', label: '已投岗', decision: 'APPLIED' },
  { key: 'ABANDONED', label: '放弃岗', decision: 'ABANDONED' },
]

const SAMPLE_JD = `Java 后端开发工程师
字节跳动 · 杭州 · 20-35K
岗位职责：
1. 负责核心业务系统的设计与开发；
2. 参与高并发场景的性能优化。
任职要求：
1. 3 年以上 Java 开发经验，熟悉 Spring Boot；
2. 熟悉 MySQL、Redis，有分布式系统经验优先。`

function mapJob(job) {
  const meta = [job.title, job.city, job.salary_range].filter(Boolean).join(' · ')
  const parseText = job.parse_status === 'FAILED'
    ? '解析失败 · 原文已保存'
    : job.parse_status === 'PARSED'
      ? '已解析'
      : `${PARSE_TEXT[job.parse_status] || '待解析'} · 原文已保存`
  return {
    id: job.id,
    applicationId: job.application_id || '',
    initial: (job.company || job.title || '岗').slice(0, 1),
    company: job.company || job.title || '待解析岗位',
    meta: meta || '等待解析岗位信息',
    decisionText: DECISION_TEXT[job.decision] || job.decision,
    decisionClass: DECISION_CLASS[job.decision] || 'neutral',
    parseText: `${parseText}${job.match_score !== null && job.match_score !== undefined ? ` · 匹配 ${job.match_score}` : ''}`,
  }
}

Page({
  data: {
    contentTop: 64,
    filters: FILTERS,
    activeFilter: 'ALL',
    jobs: [],
    cursor: '',
    hasMore: false,
    loading: true,
    loadingMore: false,
    error: '',
    importVisible: false,
    importSource: 'paste',
    importUrl: '',
    importTitle: '',
    sourceType: 'TEXT',
    sourceUrl: '',
    importing: false,
    // 新增岗位时直接选择归属；APPLIED 会同步创建投递记录
    decision: 'STASHED',
    channelLabels: ['BOSS 直聘', '公司官网', '内推', '求职群', '其他'],
    channelValues: ['BOSS', 'OFFICIAL', 'REFERRAL', 'GROUP', 'OTHER'],
    channelIndex: 0,
    channelLabel: 'BOSS 直聘',
    abandonReasons: [
      { label: '岗位不匹配', value: 'MISMATCH' },
      { label: '城市不合适', value: 'LOCATION' },
      { label: '薪资不合适', value: 'SALARY' },
      { label: '岗位已关闭', value: 'CLOSED' },
      { label: '其他', value: 'OTHER' },
    ],
    abandonReasonIndex: 0,
    abandonReasonLabel: '岗位不匹配',
    jdText: '',
    charCount: 0,
    saving: false,
    duplicateVisible: false,
    duplicateJobId: '',
    closing: false,
    duplicateClosing: false,
    listAnim: true,
    // 弹窗打开时锁住页面滚动，避免底层页面跟着滑动
    pageLocked: false,
  },

  onLoad(options) {
    this.setData({ contentTop: getContentTop() })
    // 支持从看板带筛选参数进来，例如 ?filter=STASHED
    const filter = options && options.filter
    if (filter && FILTERS.some(item => item.key === filter)) {
      this.setData({ activeFilter: filter })
    }
    if (options && options.import === '1') {
      this.openImport()
    }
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

  onReachBottom() {
    this.load(false)
  },

  onUnload() {
    if (this.importCloseTimer) {
      clearTimeout(this.importCloseTimer)
      this.importCloseTimer = null
    }
    if (this.duplicateCloseTimer) {
      clearTimeout(this.duplicateCloseTimer)
      this.duplicateCloseTimer = null
    }
  },

  /**
   * 按当前 decision 筛选拉取岗位列表；reset=false 时用游标追加下一页。
   */
  load(reset) {
    const append = reset === false
    if (append && (!this.data.hasMore || this.data.loading || this.data.loadingMore)) {
      return Promise.resolve()
    }
    const filter = FILTERS.find(item => item.key === this.data.activeFilter) || FILTERS[0]
    const seq = (this.loadSeq || 0) + 1
    this.loadSeq = seq
    const cursor = append ? this.data.cursor : ''
    let url = '/jobs?limit=20'
    if (filter.decision) url += `&decision=${filter.decision}`
    if (cursor) url += `&cursor=${encodeURIComponent(cursor)}`

    this.setData(append ? { loadingMore: true } : { loading: true, error: '' })
    return request(url)
      .then(data => {
        if (seq !== this.loadSeq) return
        const mapped = (data.items || []).map(mapJob)
        this.setData({
          jobs: append ? this.data.jobs.concat(mapped) : mapped,
          cursor: data.next_cursor || '',
          hasMore: Boolean(data.next_cursor),
          loading: false,
          loadingMore: false,
        })
      })
      .catch(err => {
        if (seq !== this.loadSeq) return
        this.setData({ loading: false, loadingMore: false })
        if (err.status === 401) {
          clearTokens()
          wx.reLaunch({ url: '/pages/login/index' })
          return
        }
        if (append) {
          wx.showToast({ title: err.message || '加载更多失败', icon: 'none' })
          return
        }
        this.setData({ error: err.message || '岗位加载失败' })
      })
  },

  setFilter(event) {
    const key = event.currentTarget.dataset.filter
    if (key === this.data.activeFilter) return
    this.setData({ activeFilter: key, listAnim: false }, () => {
      this.load().then(() => this.setData({ listAnim: true }))
    })
  },

  openImport() {
    // 清掉上一次关闭/重复提示可能残留的定时器，避免新弹层被旧回调关掉。
    if (this.importCloseTimer) {
      clearTimeout(this.importCloseTimer)
      this.importCloseTimer = null
    }
    if (this.duplicateCloseTimer) {
      clearTimeout(this.duplicateCloseTimer)
      this.duplicateCloseTimer = null
    }
    this.setData({
      importVisible: true,
      duplicateVisible: false,
      duplicateClosing: false,
      closing: false,
      pageLocked: true,
      importing: false,
      saving: false,
      importSource: 'paste',
      importUrl: '',
      importTitle: '',
      sourceType: 'TEXT',
      sourceUrl: '',
      decision: 'STASHED',
      channelIndex: 0,
      channelLabel: 'BOSS 直聘',
      abandonReasonIndex: 0,
      abandonReasonLabel: '岗位不匹配',
    })
  },

  closeImport() {
    if (this.data.saving) return
    this.dismissImport()
  },

  /** 不做淡出动画，直接移除节点，避免输入框聚焦时出现合成层发虚。 */
  dismissImport(after) {
    if (this.data.closing) return
    this.setData({ closing: true })
    if (this.importCloseTimer) clearTimeout(this.importCloseTimer)
    this.importCloseTimer = setTimeout(() => {
      this.importCloseTimer = null
      this.setData({ importVisible: false, closing: false, pageLocked: false })
      if (after) after()
    }, 60)
  },

  noop() {},

  setSource(event) {
    this.setData({ importSource: event.currentTarget.dataset.source })
  },

  setDecision(event) {
    this.setData({ decision: event.currentTarget.dataset.decision })
  },

  onChannelChange(event) {
    const channelIndex = Number(event.detail.value)
    this.setData({
      channelIndex,
      channelLabel: this.data.channelLabels[channelIndex] || '其他',
    })
  },

  onAbandonReasonChange(event) {
    const abandonReasonIndex = Number(event.detail.value)
    const reason = this.data.abandonReasons[abandonReasonIndex] || this.data.abandonReasons[0]
    this.setData({
      abandonReasonIndex,
      abandonReasonLabel: reason.label,
    })
  },

  onUrlInput(event) {
    this.setData({ importUrl: event.detail.value })
  },

  onJdInput(event) {
    const value = event.detail.value
    this.setData({ jdText: value, charCount: value.length })
  },

  /** 链接导入：后端抓取公网正文，成功后半成品文本仍可编辑。 */
  readLink() {
    const url = (this.data.importUrl || '').trim()
    if (!/^https?:\/\//i.test(url)) {
      wx.showToast({ title: '请填写 http/https 链接', icon: 'none' })
      return
    }
    if (this.data.importing) return
    this.setData({ importing: true })
    request('/jobs/imports/link', { method: 'POST', data: { url } })
      .then(data => this.applyImportedText(data, '链接正文已读取'))
      .catch(err => {
        this.setData({ importing: false })
        if (err.status === 401) {
          clearTokens()
          wx.reLaunch({ url: '/pages/login/index' })
          return
        }
        wx.showToast({ title: err.message || '链接读取失败', icon: 'none' })
      })
  },

  /** 截图导入：上传到视觉 OCR 接口，识别结果先评审再保存。 */
  chooseScreenshot() {
    if (this.data.importing) return
    wx.chooseMedia({
      count: 1,
      mediaType: ['image'],
      sourceType: ['album', 'camera'],
      success: res => {
        const file = (res.tempFiles || [])[0]
        if (file) this.prepareScreenshot(file)
      },
    })
  },

  /** 统一压成 jpg 再上传，兼容 iPhone 相册常见的 HEIC 临时文件。 */
  prepareScreenshot(file) {
    wx.compressImage({
      src: file.tempFilePath,
      quality: 82,
      success: res => this.uploadScreenshot({ tempFilePath: res.tempFilePath }),
      fail: () => this.uploadScreenshot(file),
    })
  },

  uploadScreenshot(file) {
    this.setData({ importing: true })
    wx.showLoading({ title: '正在识别', mask: true })
    upload('/jobs/imports/image', file.tempFilePath)
      .then(data => {
        wx.hideLoading()
        this.applyImportedText(data, '截图文字已识别')
      })
      .catch(err => {
        wx.hideLoading()
        this.setData({ importing: false })
        if (err.status === 401) {
          clearTokens()
          wx.reLaunch({ url: '/pages/login/index' })
          return
        }
        if (ai.isAiConsentError(err)) {
          ai.showAiConsentPrompt()
          return
        }
        wx.showToast({ title: err.message || '上传失败', icon: 'none' })
      })
  },

  /** 导入结果填回文本框，同时记录来源类型和链接，保存岗位时一起提交。 */
  applyImportedText(data, toastTitle) {
    const text = data.text || ''
    this.setData({
      importing: false,
      importSource: 'paste',
      jdText: text,
      charCount: text.length,
      importTitle: data.title || (data.source_type === 'SCREENSHOT' ? '截图识别结果' : '链接正文'),
      sourceType: data.source_type || 'TEXT',
      sourceUrl: data.source_url || '',
    })
    wx.showToast({ title: toastTitle, icon: 'success' })
  },

  /** 直接读剪贴板，绕过部分机型 textarea 聚焦/输入异常的问题。 */
  pasteFromClipboard() {
    wx.getClipboardData({
      success: res => {
        const text = (res.data || '').trim()
        if (!text) {
          wx.showToast({ title: '剪贴板是空的', icon: 'none' })
          return
        }
        this.setData({
          jdText: text,
          charCount: text.length,
          importTitle: '',
          sourceType: 'TEXT',
          sourceUrl: '',
        })
        wx.showToast({ title: '已粘贴', icon: 'success' })
      },
      fail: () => wx.showToast({ title: '读取剪贴板失败', icon: 'none' }),
    })
  },

  fillSample() {
    this.setData({
      jdText: SAMPLE_JD,
      charCount: SAMPLE_JD.length,
      importTitle: '',
      sourceType: 'TEXT',
      sourceUrl: '',
    })
  },

  /**
   * 保存 JD 后创建岗位，后端会同步解析；成功后直接进详情看解析结果。
   */
  saveJob(ignoreDuplicate) {
    const text = this.data.jdText.trim()
    if (!text) {
      wx.showToast({ title: 'JD 不能为空', icon: 'none' })
      return
    }
    if (this.data.saving) return
    this.setData({ saving: true })
    request('/jobs', {
      method: 'POST',
      data: {
        jd_raw: text,
        channel: this.data.decision === 'APPLIED'
          ? (this.data.channelValues[this.data.channelIndex] || 'OTHER')
          : 'OTHER',
        decision: this.data.decision,
        abandon_reason: this.data.decision === 'ABANDONED'
          ? (this.data.abandonReasons[this.data.abandonReasonIndex] || this.data.abandonReasons[0]).value
          : undefined,
        source_type: this.data.sourceType || 'TEXT',
        source_url: this.data.sourceUrl || '',
        ignore_duplicate: ignoreDuplicate === true ? true : undefined,
      },
    })
      .then(job => {
        this.setData({ saving: false })
        const jobId = job.id
        // 先播完弹层关闭动画，再刷新列表；给用户“继续添加”或“查看详情”的选择。
        this.dismissImport(() => {
          this.setData({
            jdText: '',
            charCount: 0,
            importTitle: '',
            sourceType: 'TEXT',
            sourceUrl: '',
            activeFilter: 'ALL',
            decision: 'STASHED',
            channelIndex: 0,
            channelLabel: 'BOSS 直聘',
            abandonReasonIndex: 0,
            abandonReasonLabel: '岗位不匹配',
          })
          const afterRefresh = () => this.showPostSaveActions(jobId)
          this.load().then(afterRefresh, afterRefresh)
        })
      })
      .catch(err => {
        this.setData({ saving: false })
        if (err.code === 40902 && err.data && (err.data.duplicate_job_id || err.data.draft_job_id)) {
          // 重复岗位不继续创建：先收起导入弹层，再弹重复提示
          this.dismissImport(() => {
            this.setData({
              duplicateVisible: true,
              duplicateJobId: err.data.duplicate_job_id || err.data.draft_job_id,
              pageLocked: true,
            })
          })
          return
        }
        wx.showToast({ title: err.message || '保存失败', icon: 'none' })
      })
  },

  /** 保存成功后不强制跳详情，让用户明确选择继续添加还是查看详情。 */
  showPostSaveActions(jobId) {
    if (!getTokens()) return
    wx.showActionSheet({
      itemList: ['继续添加岗位', '查看岗位详情'],
      success: res => {
        if (res.tapIndex === 0) {
          this.openImport()
          return
        }
        if (jobId) {
          wx.navigateTo({ url: `/pages/job-detail/index?id=${jobId}` })
        }
      },
    })
  },

  closeDuplicate() {
    this.dismissDuplicate()
  },

  /** 确认是另一个岗位：跳过判重后继续创建。 */
  continueCreate() {
    if (this.data.saving || this.data.duplicateClosing) return
    const text = (this.data.jdText || '').trim()
    if (!text) {
      this.dismissDuplicate()
      return
    }
    this.dismissDuplicate(() => this.saveJob(true))
  },

  /** 合并到已有岗位：保留已有投递和报告，只追加 JD 来源并重新解析。 */
  mergeDuplicate() {
    const id = this.data.duplicateJobId
    const text = (this.data.jdText || '').trim()
    if (!id || !text || this.data.saving || this.data.duplicateClosing) return
    this.setData({ saving: true })
    request(`/jobs/${id}/merge`, {
      method: 'POST',
      data: {
        jd_raw: text,
        source_type: this.data.sourceType || 'TEXT',
        source_url: this.data.sourceUrl || '',
      },
    })
      .then(() => {
        this.setData({ saving: false })
        this.dismissDuplicate(() => {
          wx.showToast({ title: '已合并到已有岗位', icon: 'success' })
          wx.navigateTo({ url: `/pages/job-detail/index?id=${id}` })
        })
      })
      .catch(err => {
        this.setData({ saving: false })
        if (err.status === 401) {
          clearTokens()
          wx.reLaunch({ url: '/pages/login/index' })
          return
        }
        wx.showToast({ title: err.message || '合并失败', icon: 'none' })
      })
  },

  dismissDuplicate(after) {
    if (this.data.duplicateClosing) return
    this.setData({ duplicateClosing: true })
    if (this.duplicateCloseTimer) clearTimeout(this.duplicateCloseTimer)
    this.duplicateCloseTimer = setTimeout(() => {
      this.duplicateCloseTimer = null
      this.setData({
        duplicateVisible: false,
        duplicateClosing: false,
        duplicateJobId: '',
        pageLocked: false,
      })
      if (after) after()
    }, 340)
  },

  goDuplicateJob() {
    const id = this.data.duplicateJobId
    this.dismissDuplicate(() => {
      if (id) {
        wx.navigateTo({ url: `/pages/job-detail/index?id=${id}` })
      }
    })
  },

  goBack() {
    const pages = getCurrentPages()
    if (pages.length > 1) {
      wx.navigateBack()
      return
    }
    wx.switchTab({ url: '/pages/today/index' })
  },

  handleJobTap(event) {
    const job = this.data.jobs[event.currentTarget.dataset.index]
    if (!job) return
    wx.navigateTo({ url: `/pages/job-detail/index?id=${job.id}` })
  },

  goPicker() {
    wx.navigateTo({ url: '/pages/job-picker/index' })
  },
})
