// 能力库：项目 / 实习 / 技能 / 奖项条目，数据来自 /resume 和能力条目 CRUD 接口。
// 每次新增、修改或删除都会生成新的简历版本快照，历史报告继续引用旧快照。
const { request, upload, getTokens, clearTokens } = require('../../utils/request')
const { getContentTop } = require('../../utils/layout')

const CATEGORIES = [
  { key: 'PROJECT', label: '项目' },
  { key: 'INTERNSHIP', label: '实习' },
  { key: 'SKILL', label: '技能' },
  { key: 'AWARD', label: '奖项' },
]

const CATEGORY_META = {
  PROJECT: { label: '项目', tone: 'blue' },
  INTERNSHIP: { label: '实习', tone: 'green' },
  SKILL: { label: '技能', tone: 'orange' },
  AWARD: { label: '奖项', tone: 'neutral' },
}

// 四类证据共用同一套字段，但填写提示和示例不同，避免看起来完全一样
const CATEGORY_HINTS = {
  PROJECT: '项目：课程、个人或开源项目，写清你负责的部分和最终结果。',
  INTERNSHIP: '实习：公司里的真实工作，写负责模块、协作方式和交付结果。',
  SKILL: '技能：可验证的能力，写使用场景和熟练程度。',
  AWARD: '奖项：竞赛、奖学金或荣誉，写级别、名次和时间。',
}

const CATEGORY_PLACEHOLDERS = {
  PROJECT: { title: '如 订单中心 · 异步化改造', content: '你负责什么、怎么做的、上线后结果如何' },
  INTERNSHIP: { title: '如 字节跳动 · 后端开发实习', content: '负责的模块、和谁协作、交付了什么' },
  SKILL: { title: '如 Java · 并发与 JVM 调优', content: '在哪个场景用过、解决了什么问题' },
  AWARD: { title: '如 蓝桥杯 · 省一等奖', content: '比赛规模、名次、你参与的角色' },
}

/** 根据类型返回弹窗里的提示文案和占位示例。 */
function categoryCopy(category) {
  const key = CATEGORY_HINTS[category] ? category : 'PROJECT'
  const placeholders = CATEGORY_PLACEHOLDERS[key]
  return {
    categoryHint: CATEGORY_HINTS[key],
    titlePlaceholder: placeholders.title,
    contentPlaceholder: placeholders.content,
  }
}

function emptyForm() {
  return { category: 'PROJECT', title: '', content: '', metrics: '', tags: [] }
}

function itemTags(item) {
  return (item.skill_tags || []).filter(Boolean)
}

/** 导入候选条目在不同分类下的中文名。 */
function categoryLabel(category) {
  return (CATEGORY_META[category] || { label: '项目' }).label
}

/**
 * 证据完整度（整体）：不是岗位匹配分，只衡量能力库自身的可引用程度。
 * 基础 20 分 + 四类覆盖 40 分 + 有量化结果 20 分 + 有技能标签 20 分。
 */
function completenessDetail(items) {
  if (!items.length) {
    return { score: 0, categoryCount: 0, metricsCount: 0, tagsCount: 0, total: 0 }
  }
  const categories = new Set(items.map(item => item.category).filter(Boolean))
  const metricsCount = items.filter(item => (item.metrics || '').trim()).length
  const tagsCount = items.filter(item => itemTags(item).length > 0).length
  const score = 20 + categories.size * 10
    + (metricsCount / items.length) * 20
    + (tagsCount / items.length) * 20
  return {
    score: Math.min(100, Math.round(score)),
    categoryCount: categories.size,
    metricsCount,
    tagsCount,
    total: items.length,
  }
}

/**
 * 单条证据的完整度：四个字段等权，用来回答「这条缺什么」。
 */
function itemCompleteness(item) {
  const checks = [
    { label: '标题', done: !!(item.title || '').trim(), tip: '写清项目、公司或奖项名称' },
    { label: '事实描述', done: !!(item.content || '').trim(), tip: '写你负责什么、怎么做的' },
    { label: '量化结果', done: !!(item.metrics || '').trim(), tip: '补充 QPS、耗时、体量等数字' },
    { label: '技能标签', done: itemTags(item).length > 0, tip: '补充参与岗位匹配的关键词' },
  ]
  const done = checks.filter(check => check.done).length
  return { score: Math.round((done / checks.length) * 100), checks }
}

function mapCard(item) {
  const meta = CATEGORY_META[item.category] || { label: '其他', tone: 'neutral' }
  const tags = itemTags(item)
  return {
    id: item.id,
    category: item.category,
    tag: meta.label,
    tagClass: meta.tone,
    right: `${itemCompleteness(item).score}%`,
    title: item.title,
    desc: item.metrics ? `${item.content} · ${item.metrics}` : item.content,
    chips: tags,
  }
}

Page({
  data: {
    contentTop: 64,
    loading: true,
    error: '',
    ability: { score: 0, stats: '还没有能力条目', cards: [] },
    rawItems: [],
    allCards: [],
    scoreDetail: null,
    categories: CATEGORIES,
    filter: 'ALL',
    keyword: '',
    // 弹窗打开时锁住页面滚动，避免底层页面跟着滑动
    pageLocked: false,
    editorVisible: false,
    editingId: '',
    editingVersion: 0,
    form: emptyForm(),
    categoryHint: CATEGORY_HINTS.PROJECT,
    titlePlaceholder: CATEGORY_PLACEHOLDERS.PROJECT.title,
    contentPlaceholder: CATEGORY_PLACEHOLDERS.PROJECT.content,
    tagInput: '',
    saving: false,
    // 批量管理：选中多条后一次软删，只生成一个新版本
    selecting: false,
    selectedIds: [],
    allSelected: false,
    batchDeleting: false,
    // 简历文件导入
    importVisible: false,
    importId: '',
    importFileName: '',
    importItems: [],
    importSelectedCount: 0,
    importing: false,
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

  /** 拉取能力库与默认版本；条目和版本都由后端返回。 */
  load() {
    this.setData({ loading: true, error: '' })
    return request('/resume')
      .then(data => this.applyResume(data))
      .catch(err => {
        this.setData({ loading: false })
        if (err.status === 401) {
          clearTokens()
          wx.reLaunch({ url: '/pages/login/index' })
          return
        }
        this.setData({ error: err.message || '能力库加载失败' })
      })
  },

  applyResume(data) {
    const items = Array.isArray(data.items) ? data.items : []
    const version = data.version || null
    const tagSet = new Set()
    items.forEach(item => itemTags(item).forEach(tag => tagSet.add(tag.toLowerCase())))
    const versionText = version
      ? (version.is_default ? '默认版' : (version.name || '已建版本'))
      : '尚未生成版本'
    const detail = completenessDetail(items)
    this.setData({
      loading: false,
      error: '',
      rawItems: items,
      allCards: items.map(mapCard),
      scoreDetail: detail,
      ability: {
        score: detail.score,
        stats: `${items.length} 条记录 · ${tagSet.size} 个技能标签 · ${versionText}`,
        cards: [],
      },
    })
    this.applyFilter()
  },

  /** 类型 + 关键词都在本地过滤，不改后端查询。 */
  applyFilter() {
    const keyword = (this.data.keyword || '').trim().toLowerCase()
    const filter = this.data.filter
    const cards = this.data.allCards.filter(card => {
      if (filter !== 'ALL' && card.category !== filter) return false
      if (!keyword) return true
      const haystack = `${card.title || ''} ${card.desc || ''} ${(card.chips || []).join(' ')}`
        .toLowerCase()
      return haystack.indexOf(keyword) >= 0
    })
    this.setData({ 'ability.cards': cards })
  },

  setFilter(event) {
    if (this.data.selecting) this.exitSelecting()
    const filter = event.currentTarget.dataset.key || 'ALL'
    this.setData({ filter }, () => this.applyFilter())
  },

  onKeywordInput(event) {
    if (this.data.selecting) this.exitSelecting()
    this.setData({ keyword: event.detail.value })
    this.applyFilter()
  },

  clearKeyword() {
    this.setData({ keyword: '' })
    this.applyFilter()
  },

  clearFilters() {
    this.setData({ filter: 'ALL', keyword: '' }, () => this.applyFilter())
  },

  /** 整体完成度：用白话说明分数来源和还能补什么。 */
  showOverallScore() {
    const detail = this.data.scoreDetail
    if (!detail) return
    const missingMetrics = detail.total - detail.metricsCount
    const missingTags = detail.total - detail.tagsCount
    const tips = []
    if (detail.categoryCount < 4) {
      tips.push(`再补 ${4 - detail.categoryCount} 个类型（项目 / 实习 / 技能 / 奖项）`)
    }
    if (missingMetrics > 0) {
      tips.push(`给 ${missingMetrics} 条补上量化结果`)
    }
    if (missingTags > 0) {
      tips.push(`给 ${missingTags} 条补上技能标签`)
    }
    const tipText = tips.length
      ? `想再提高：${tips.join('；')}。`
      : '四类齐全，每条都有量化结果和标签，保持就好。'
    wx.showModal({
      title: `材料完整度 ${detail.score}%`,
      content: `你有 ${detail.total} 条能力，覆盖了项目、实习、技能、奖项中的 ${detail.categoryCount} 类；`
        + `${detail.metricsCount} 条写了量化结果，${detail.tagsCount} 条有技能标签。\n\n`
        + '写得越全，这个分数越高。它只说明这些材料好不好用来做匹配，不是岗位匹配分。\n\n'
        + tipText,
      showCancel: false,
      confirmText: '知道了',
    })
  },

  /** 单条完成度：列出已经写好的部分和还要补的部分。 */
  showCompleteness(event) {
    const id = String(event.currentTarget.dataset.id || '')
    const item = this.data.rawItems.find(entry => entry.id === id)
    if (!item) return
    const detail = itemCompleteness(item)
    const doneLabels = detail.checks.filter(check => check.done).map(check => check.label)
    const missing = detail.checks.filter(check => !check.done)
    const doneText = doneLabels.length
      ? `已经写好：${doneLabels.join('、')}`
      : '这条还没有填写内容'
    const missingText = missing.length
      ? `还需要补：\n${missing.map(check => `· ${check.label}：${check.tip}`).join('\n')}`
      : '四个部分都写好了，可以直接用在匹配报告里。'
    wx.showModal({
      title: '这条材料还缺什么',
      content: `完整度 ${detail.score}%。\n\n${doneText}\n\n${missingText}`,
      showCancel: false,
      confirmText: '知道了',
    })
  },

  /** 新增：打开空白表单。 */
  addAbility() {
    const form = emptyForm()
    this.setData({
      editorVisible: true,
      pageLocked: true,
      editingId: '',
      editingVersion: 0,
      form,
      ...categoryCopy(form.category),
      tagInput: '',
    })
  },

  /** 编辑：从列表原始数据回填表单，保存时带上条目 version。 */
  editEvidence(event) {
    const id = event.currentTarget.dataset.id
    const item = this.data.rawItems.find(entry => entry.id === id)
    if (!item) return
    const form = {
      category: item.category,
      title: item.title || '',
      content: item.content || '',
      metrics: item.metrics || '',
      tags: itemTags(item),
    }
    this.setData({
      editorVisible: true,
      pageLocked: true,
      editingId: id,
      editingVersion: item.version || 1,
      form,
      ...categoryCopy(form.category),
      tagInput: '',
    })
  },

  closeEditor() {
    if (this.data.saving) return
    this.setData({ editorVisible: false, pageLocked: false })
  },

  /** 切换类型时同步更新说明文案和输入框示例。 */
  selectCategory(event) {
    const category = event.currentTarget.dataset.category
    this.setData({
      'form.category': category,
      ...categoryCopy(category),
    })
  },

  onFieldInput(event) {
    const field = event.currentTarget.dataset.field
    this.setData({ [`form.${field}`]: event.detail.value })
  },

  onTagInput(event) {
    this.setData({ tagInput: event.detail.value })
  },

  /** 失焦时也尝试添加，避免键盘打开时第一次点击按钮被吞掉。 */
  onTagBlur() {
    this.addTag()
  },

  /** 添加技能标签：去空白、忽略大小写重复、最多 10 个。 */
  addTag() {
    const value = (this.data.tagInput || '').trim()
    if (!value) return
    const tags = this.data.form.tags.slice()
    if (tags.some(tag => tag.toLowerCase() === value.toLowerCase())) {
      this.setData({ tagInput: '' })
      return
    }
    if (tags.length >= 10) {
      wx.showToast({ title: '最多添加 10 个标签', icon: 'none' })
      return
    }
    tags.push(value.slice(0, 64))
    this.setData({ 'form.tags': tags, tagInput: '' })
  },

  removeTag(event) {
    const index = Number(event.currentTarget.dataset.index)
    const tags = this.data.form.tags.slice()
    tags.splice(index, 1)
    this.setData({ 'form.tags': tags })
  },

  /** 保存：新增走 POST，编辑走 PATCH；成功后重新拉取列表和新版本信息。 */
  saveAbility() {
    if (this.data.saving) return
    const form = this.data.form
    const title = (form.title || '').trim()
    const content = (form.content || '').trim()
    if (!title) {
      wx.showToast({ title: '请填写标题', icon: 'none' })
      return
    }
    if (!content) {
      wx.showToast({ title: '请填写事实描述', icon: 'none' })
      return
    }

    const payload = {
      category: form.category,
      title,
      content,
      metrics: (form.metrics || '').trim(),
      skill_tags: form.tags,
    }
    this.setData({ saving: true })

    const editingId = this.data.editingId
    const task = editingId
      ? request(`/resume/items/${editingId}`, {
        method: 'PATCH',
        data: Object.assign({}, payload, { version: this.data.editingVersion }),
      })
      : request('/resume/items', {
        method: 'POST',
        data: Object.assign({ category: form.category }, payload),
      })

    task
      .then(() => {
        this.setData({ saving: false, editorVisible: false, pageLocked: false })
        wx.showToast({ title: editingId ? '已保存新快照' : '已新增能力', icon: 'success' })
        this.load()
      })
      .catch(err => {
        this.setData({ saving: false })
        if (err.status === 401) {
          clearTokens()
          wx.reLaunch({ url: '/pages/login/index' })
          return
        }
        if (err.code === 40903) {
          wx.showModal({
            title: '内容已更新',
            content: '这条能力已在其他页面被修改，刷新后再试。',
            showCancel: false,
            confirmText: '知道了',
            success: () => this.load(),
          })
          return
        }
        wx.showToast({ title: err.message || '保存失败', icon: 'none' })
      })
  },

  /** 删除为软删，历史报告引用的是旧版本快照。 */
  deleteAbility() {
    const id = this.data.editingId
    if (!id || this.data.saving) return
    wx.showModal({
      title: '删除这条能力？',
      content: '历史报告仍会保留当时的版本快照，不会被改写。',
      confirmText: '删除',
      confirmColor: '#a83b35',
      success: res => {
        if (!res.confirm) return
        this.setData({ saving: true })
        request(`/resume/items/${id}`, { method: 'DELETE' })
          .then(() => {
            this.setData({ saving: false, editorVisible: false, pageLocked: false })
            wx.showToast({ title: '已删除', icon: 'success' })
            this.load()
          })
          .catch(err => {
            this.setData({ saving: false })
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

  /** 从聊天文件选择简历，上传后由后端解析成候选能力条目。 */
  chooseResumeFile() {
    wx.chooseMessageFile({
      count: 1,
      type: 'file',
      extension: ['pdf', 'docx', 'txt', 'md'],
      success: res => {
        const file = (res.tempFiles || [])[0]
        if (file) this.uploadResume(file)
      },
    })
  },

  uploadResume(file) {
    if (this.data.importing) return
    this.setData({ importing: true })
    wx.showLoading({ title: '正在解析', mask: true })
    upload('/resume/imports', file.path)
      .then(data => {
        wx.hideLoading()
        const items = (data.items || []).map(item => Object.assign({}, item, {
          checked: true,
          categoryText: categoryLabel(item.category),
        }))
        this.setData({
          importing: false,
          importVisible: true,
          pageLocked: true,
          importId: data.import_id,
          importFileName: data.original_name || '简历',
          importItems: items,
          importSelectedCount: items.length,
        })
      })
      .catch(err => {
        wx.hideLoading()
        this.setData({ importing: false })
        if (err.status === 401) {
          clearTokens()
          wx.reLaunch({ url: '/pages/login/index' })
          return
        }
        wx.showToast({ title: err.message || '上传失败', icon: 'none' })
      })
  },

  toggleImportItem(event) {
    const index = Number(event.currentTarget.dataset.index)
    const items = this.data.importItems.slice()
    if (!items[index]) return
    items[index] = Object.assign({}, items[index], { checked: !items[index].checked })
    this.setData({
      importItems: items,
      importSelectedCount: items.filter(item => item.checked).length,
    })
  },

  closeImport() {
    if (this.data.importing) return
    this.setData({
      importVisible: false,
      pageLocked: false,
      importItems: [],
      importSelectedCount: 0,
    })
  },

  /** 确认后批量写入能力库，并生成新的简历版本快照。 */
  confirmImport() {
    const selected = this.data.importItems.filter(item => item.checked)
    if (!selected.length) {
      wx.showToast({ title: '请至少选择一条', icon: 'none' })
      return
    }
    if (this.data.importing) return
    this.setData({ importing: true })
    const items = selected.map(item => ({
      category: item.category,
      title: item.title,
      content: item.content,
      metrics: item.metrics || '',
      skill_tags: item.skill_tags || [],
    }))
    request(`/resume/imports/${this.data.importId}/confirm`, {
      method: 'POST',
      data: { items },
    })
      .then(() => {
        this.setData({
          importing: false,
          importVisible: false,
          pageLocked: false,
          importItems: [],
          importSelectedCount: 0,
        })
        wx.showToast({ title: `已导入 ${selected.length} 条`, icon: 'success' })
        this.load()
      })
      .catch(err => {
        this.setData({ importing: false })
        wx.showToast({ title: err.message || '导入失败', icon: 'none' })
      })
  },

  /** 说明版本快照规则，避免用户把“保存”理解成覆盖历史。 */
  showMore() {
    wx.showActionSheet({
      itemList: ['批量管理能力', '能力库说明'],
      success: res => {
        if (res.tapIndex === 0) {
          this.startSelecting()
          return
        }
        wx.showModal({
          title: '能力库说明',
          content: '每次保存或删除都会生成新的简历版本快照；历史报告继续引用旧快照，不会被改写。',
          showCancel: false,
          confirmText: '知道了',
        })
      },
    })
  },

  /** 进入批量管理：卡片点击改为选择，底部出现删除操作条。 */
  startSelecting() {
    const cards = this.data.ability.cards.map(card =>
      Object.assign({}, card, { selected: false })
    )
    this.setData({
      selecting: true,
      selectedIds: [],
      allSelected: false,
      'ability.cards': cards,
    })
  },

  exitSelecting() {
    if (this.data.batchDeleting) return
    this.setData({ selecting: false, selectedIds: [], allSelected: false })
    const cards = this.data.ability.cards.map(card => Object.assign({}, card, { selected: false }))
    this.setData({ 'ability.cards': cards })
  },

  /** 管理模式下点击卡片切换选中，否则打开编辑弹窗。 */
  onCardTap(event) {
    if (!this.data.selecting) {
      this.editEvidence(event)
      return
    }
    const id = String(event.currentTarget.dataset.id || '')
    if (!id) return
    const cards = this.data.ability.cards.map(card =>
      card.id === id ? Object.assign({}, card, { selected: !card.selected }) : card
    )
    const selectedIds = cards.filter(card => card.selected).map(card => card.id)
    this.setData({
      'ability.cards': cards,
      selectedIds,
      allSelected: cards.length > 0 && selectedIds.length === cards.length,
    })
  },

  toggleSelectAll() {
    const allSelected = !this.data.allSelected
    const cards = this.data.ability.cards.map(card =>
      Object.assign({}, card, { selected: allSelected })
    )
    this.setData({
      'ability.cards': cards,
      allSelected,
      selectedIds: allSelected ? cards.map(card => card.id) : [],
    })
  },

  /** 批量删除：后端逐条软删并只生成一次新版本快照。 */
  deleteSelected() {
    const ids = this.data.selectedIds.slice()
    if (!ids.length || this.data.batchDeleting) return
    wx.showModal({
      title: `删除选中的 ${ids.length} 条能力？`,
      content: '历史报告仍会保留当时的版本快照，不会被改写。',
      confirmText: '删除',
      confirmColor: '#a83b35',
      success: res => {
        if (!res.confirm) return
        this.setData({ batchDeleting: true })
        request('/resume/items/batch-delete', {
          method: 'POST',
          data: { ids },
        })
          .then(data => {
            this.setData({
              batchDeleting: false,
              selecting: false,
              selectedIds: [],
              allSelected: false,
            })
            wx.showToast({ title: `已删除 ${data.deleted || ids.length} 条`, icon: 'success' })
            this.load()
          })
          .catch(err => {
            this.setData({ batchDeleting: false })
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

  goBack() {
    const pages = getCurrentPages()
    if (pages.length > 1) {
      wx.navigateBack()
      return
    }
    wx.switchTab({ url: '/pages/today/index' })
  },
})
