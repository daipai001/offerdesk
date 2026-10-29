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

function versionDate(value) {
  const text = String(value || '')
  return text ? text.slice(0, 10) : '时间未知'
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
    contentRefreshing: false,
    error: '',
    ability: { score: 0, stats: '还没有能力条目', cards: [] },
    rawItems: [],
    allCards: [],
    scoreDetail: null,
    categories: CATEGORIES,
    filter: 'ALL',
    keyword: '',
    // 多简历：最多 3 份，当前简历的能力条目和版本才展示在页面里
    resumes: [],
    currentResumeId: '',
    currentResumeName: '',
    defaultVersionName: '',
    resumeLimit: 3,
    resumeBusy: false,
    versions: [],
    versionBusy: false,
    versionVisible: false,
    versionMode: 'list',
    versionLoading: false,
    versionDetail: { id: '', name: '', isDefault: false, itemCount: 0, createdText: '', items: [] },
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
    importParseEngineText: '',
    importResumeName: '',
    importResumeDeleted: false,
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

  /** 拉取能力库与默认版本；条目和版本都由后端返回。silent=true 时只刷新内容区，switching=true 时显示切换文案。 */
  load(options) {
    const silent = Boolean(options && options.silent)
    const switching = Boolean(options && options.switching)
    if (silent) {
      this.setData(switching ? { contentRefreshing: true, error: '' } : { error: '' })
    } else {
      this.setData({ loading: true, error: '' })
    }
    const seq = (this.loadSeq || 0) + 1
    this.loadSeq = seq
    return request('/resume')
      .then(data => {
        if (seq !== this.loadSeq) return
        this.applyResume(data)
        if (switching) this.setData({ contentRefreshing: false })
      })
      .catch(err => {
        if (seq !== this.loadSeq) return
        if (switching) this.setData({ contentRefreshing: false })
        if (err.status === 401) {
          clearTokens()
          wx.reLaunch({ url: '/pages/login/index' })
          return
        }
        if (silent) {
          wx.showToast({ title: err.message || '内容刷新失败，请下拉重试', icon: 'none' })
          return
        }
        this.setData({ loading: false, error: err.message || '能力库加载失败' })
      })
  },

  applyResume(data) {
    const items = Array.isArray(data.items) ? data.items : []
    const version = data.version || null
    const resume = data.resume || null
    const resumes = Array.isArray(data.resumes) ? data.resumes : []
    const versions = Array.isArray(data.versions) ? data.versions : []
    const tagSet = new Set()
    items.forEach(item => itemTags(item).forEach(tag => tagSet.add(tag.toLowerCase())))
    const resumeName = resume ? resume.name : '我的简历'
    const detail = completenessDetail(items)
    this.setData({
      loading: false,
      error: '',
      rawItems: items,
      allCards: items.map(mapCard),
      scoreDetail: detail,
      resumes: resumes.map(item => ({
        id: item.id,
        name: item.name,
        isCurrent: !!item.is_current,
        itemCount: Number(item.item_count) || 0,
        defaultVersionId: item.default_version_id || '',
        defaultVersionName: item.default_version_name || '',
        versionCount: Number(item.version_count) || 0,
      })),
      currentResumeId: resume ? resume.id : '',
      currentResumeName: resumeName,
      defaultVersionName: version ? (version.name || '未命名版本') : '',
      resumeLimit: Number(data.resume_limit) || 3,
      versions: versions.map(item => ({
        id: item.id,
        name: item.name || '未命名版本',
        isDefault: !!item.is_default,
        itemCount: Number(item.item_count) || 0,
        createdText: versionDate(item.created_at),
        slot: /^v\d+$/.test(String(item.name || '')) ? Number(String(item.name).slice(1)) : 99,
      })).sort((a, b) => a.slot - b.slot),
      ability: {
        score: detail.score,
        stats: `当前能力库 ${items.length} 条 · ${tagSet.size} 个技能标签`,
        cards: [],
      },
    })
    this.applyFilter()
  },

  /** 点简历名切换当前简历；点当前那份则弹出重命名/删除。 */
  onResumeTap(event) {
    const id = event.currentTarget.dataset.id
    const resume = this.data.resumes.find(item => item.id === id)
    if (!resume) return
    if (resume.isCurrent) {
      this.manageResume(resume)
      return
    }
    this.switchResume(resume)
  },

  switchResume(resume) {
    if (this.data.resumeBusy) return
    this.setData({ resumeBusy: true, contentRefreshing: true })
    request(`/resume/resumes/${resume.id}/switch`, { method: 'POST' })
      .then(() => {
        this.setData({
          resumeBusy: false,
          currentResumeId: resume.id,
          currentResumeName: resume.name,
          filter: 'ALL',
          keyword: '',
          selecting: false,
          selectedIds: [],
          allSelected: false,
        })
        wx.showToast({ title: `已切换到「${resume.name}」`, icon: 'none' })
        return this.load({ silent: true, switching: true })
      })
      .catch(err => {
        this.setData({ resumeBusy: false, contentRefreshing: false })
        if (err.status === 401) {
          clearTokens()
          wx.reLaunch({ url: '/pages/login/index' })
          return
        }
        wx.showToast({ title: err.message || '切换失败', icon: 'none' })
      })
  },

  /** 当前简历的管理入口：版本、重命名或删除。 */
  manageResume(resume) {
    wx.showActionSheet({
      itemList: ['查看版本记录', '重命名', '删除这份简历'],
      success: res => {
        if (res.tapIndex === 0) this.openVersionList()
        if (res.tapIndex === 1) this.renameResume(resume)
        if (res.tapIndex === 2) this.confirmDeleteResume(resume)
      },
    })
  },

  renameResume(resume) {
    wx.showModal({
      title: '重命名简历',
      editable: true,
      placeholderText: '简历名称，例如：Java 后端版',
      content: resume.name,
      confirmText: '保存',
      success: res => {
        if (!res.confirm) return
        const name = (res.content || '').trim()
        if (!name) {
          wx.showToast({ title: '简历名不能为空', icon: 'none' })
          return
        }
        request(`/resume/resumes/${resume.id}`, { method: 'PATCH', data: { name } })
          .then(() => {
            wx.showToast({ title: '已重命名', icon: 'success' })
            this.load({ silent: true })
          })
          .catch(err => wx.showToast({ title: err.message || '重命名失败', icon: 'none' }))
      },
    })
  },

  confirmDeleteResume(resume) {
    if (this.data.resumes.length <= 1) {
      wx.showToast({ title: '至少要保留一份简历', icon: 'none' })
      return
    }
    wx.showModal({
      title: `删除「${resume.name}」？`,
      content: '这份简历的能力条目会一起删除，已生成的匹配报告仍然保留。',
      confirmText: '删除',
      confirmColor: '#a83b35',
      success: res => {
        if (!res.confirm) return
        request(`/resume/resumes/${resume.id}`, { method: 'DELETE' })
          .then(() => {
            wx.showToast({ title: '已删除', icon: 'success' })
            this.load({ silent: true })
          })
          .catch(err => wx.showToast({ title: err.message || '删除失败', icon: 'none' }))
      },
    })
  },

  /** 切换版本：加载该版本的内容到当前能力库，并作为匹配/投递使用的版本。 */
  switchVersion(event) {
    if (this.data.versionBusy) return
    const id = event.currentTarget.dataset.id
    if (!id) return
    const version = this.data.versions.find(item => item.id === id)
    this.setData({ versionBusy: true })
    request(`/resume/versions/${id}/switch`, { method: 'POST' })
      .then(() => {
        this.setData({
          versionBusy: false,
          versionVisible: false,
          pageLocked: false,
          versionMode: 'list',
          filter: 'ALL',
          keyword: '',
          selecting: false,
          selectedIds: [],
          allSelected: false,
        })
        wx.showToast({
          title: `已切换到 ${version ? version.name : '该版本'}（${version ? version.itemCount : 0} 条能力）`,
          icon: 'none',
        })
        this.load({ silent: true })
      })
      .catch(err => {
        this.setData({ versionBusy: false })
        if (err.status === 401) {
          clearTokens()
          wx.reLaunch({ url: '/pages/login/index' })
          return
        }
        wx.showToast({ title: err.message || '切换失败', icon: 'none' })
      })
  },

  /** 新建版本：复制当前能力库，最多 3 个。 */
  createVersion() {
    if (this.data.versionBusy) return
    if (this.data.versions.length >= 3) {
      wx.showModal({
        title: '版本已满 3 个',
        content: '请先打开一个历史版本并删除，再新建版本。',
        showCancel: false,
        confirmText: '知道了',
      })
      return
    }
    this.setData({ versionBusy: true })
    request('/resume/versions', { method: 'POST' })
      .then(data => {
        this.setData({ versionBusy: false })
        wx.showToast({ title: `已新建 ${data.name || '新版本'}（复制当前内容）`, icon: 'none' })
        this.load({ silent: true })
      })
      .catch(err => {
        this.setData({ versionBusy: false })
        if (err.status === 401) {
          clearTokens()
          wx.reLaunch({ url: '/pages/login/index' })
          return
        }
        wx.showToast({ title: err.message || '新建版本失败', icon: 'none' })
      })
  },

  /** 打开当前简历的版本列表；版本详情也复用同一个弹层。 */
  openVersionList() {
    this.setData({ versionVisible: true, pageLocked: true, versionMode: 'list' })
  },

  /** 查看版本快照内容；只读，不改变当前能力库。 */
  openVersion(event) {
    const id = event.currentTarget.dataset.id
    if (!id || this.data.versionLoading) return
    this.setData({
      versionVisible: true,
      pageLocked: true,
      versionMode: 'detail',
      versionLoading: true,
      versionDetail: { id: String(id), name: '版本快照', isDefault: false, itemCount: 0, createdText: '', items: [] },
    })
    request(`/resume/versions/${id}`)
      .then(data => {
        const items = (data.items || []).map(item => ({
          id: item.id,
          categoryText: categoryLabel(item.category),
          title: item.title || '未命名能力',
          content: item.content || '',
          metrics: item.metrics || '',
          tags: itemTags(item),
        }))
        this.setData({
          versionLoading: false,
          versionDetail: {
            id: data.id,
            name: data.name || '版本快照',
            isDefault: !!data.is_default,
            itemCount: Number(data.item_count) || items.length,
            createdText: versionDate(data.created_at),
            items,
          },
        })
      })
      .catch(err => {
        this.setData({ versionLoading: false, versionVisible: false, pageLocked: false })
        if (err.status === 401) {
          clearTokens()
          wx.reLaunch({ url: '/pages/login/index' })
          return
        }
        wx.showToast({ title: err.message || '版本读取失败', icon: 'none' })
      })
  },

  closeVersion() {
    if (this.data.versionLoading || this.data.versionBusy) return
    this.setData({ versionVisible: false, pageLocked: false, versionMode: 'list' })
  },

  backToVersionList() {
    this.setData({ versionMode: 'list' })
  },

  /** 给当前简历改名：入口放在「当前查看」旁边，不用再点简历胶囊。 */
  renameCurrentResume() {
    const resume = this.data.resumes.find(item => item.isCurrent)
    if (!resume) return
    this.renameResume(resume)
  },

  /** 删除当前简历：入口放在「当前查看」旁边，避免只能通过简历胶囊操作。 */
  deleteCurrentResume() {
    const resume = this.data.resumes.find(item => item.isCurrent)
    if (!resume) return
    this.confirmDeleteResume(resume)
  },

  /** 从版本详情切换：加载该版本内容并关闭弹层。 */
  switchVersionFromDetail() {
    const detail = this.data.versionDetail
    if (!detail.id || this.data.versionBusy) return
    this.setData({ versionBusy: true })
    request(`/resume/versions/${detail.id}/switch`, { method: 'POST' })
      .then(() => {
        this.setData({
          versionBusy: false,
          versionVisible: false,
          pageLocked: false,
          versionMode: 'list',
          filter: 'ALL',
          keyword: '',
          selecting: false,
          selectedIds: [],
          allSelected: false,
        })
        wx.showToast({ title: `已切换到 ${detail.name}（${detail.itemCount} 条能力）`, icon: 'none' })
        this.load({ silent: true })
      })
      .catch(err => {
        this.setData({ versionBusy: false })
        if (err.status === 401) {
          clearTokens()
          wx.reLaunch({ url: '/pages/login/index' })
          return
        }
        wx.showToast({ title: err.message || '切换失败', icon: 'none' })
      })
  },

  /** 删除历史版本：归档，不影响历史报告；当前展示的版本不能删。 */
  deleteVersion() {
    const detail = this.data.versionDetail
    if (!detail.id || detail.isDefault || this.data.versionBusy) return
    wx.showModal({
      title: `删除「${detail.name}」？`,
      content: '这个版本会从版本列表移除；历史报告仍按原版本保留。',
      confirmText: '删除',
      confirmColor: '#a83b35',
      success: res => {
        if (!res.confirm) return
        this.setData({ versionBusy: true })
        request(`/resume/versions/${detail.id}`, { method: 'DELETE' })
          .then(() => {
            this.setData({
              versionBusy: false,
              versionVisible: false,
              pageLocked: false,
              versionMode: 'list',
            })
            wx.showToast({ title: '已删除版本', icon: 'none' })
            this.load({ silent: true })
          })
          .catch(err => {
            this.setData({ versionBusy: false })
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

  /** 新建简历：最多 3 份，超限时直接提示先删一份。 */
  createResume() {
    if (this.data.resumes.length >= this.data.resumeLimit) {
      wx.showModal({
        title: `简历已满 ${this.data.resumeLimit} 份`,
        content: '请先删除一份简历，再新建。可以点「当前查看」右侧的「删除」，或点当前简历胶囊后选择删除。',
        showCancel: false,
        confirmText: '知道了',
      })
      return
    }
    wx.showModal({
      title: '新建简历',
      editable: true,
      placeholderText: '简历名称，例如：Java 后端版',
      confirmText: '新建',
      success: res => {
        if (!res.confirm) return
        const name = (res.content || '').trim()
        if (!name) {
          wx.showToast({ title: '简历名不能为空', icon: 'none' })
          return
        }
        request('/resume/resumes', { method: 'POST', data: { name } })
          .then(() => {
            wx.showToast({ title: `已新建「${name}」`, icon: 'none' })
            this.load({ silent: true })
          })
          .catch(err => wx.showToast({ title: err.message || '新建失败', icon: 'none' }))
      },
    })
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

  /** 卡片上的快捷删除：不打开编辑弹窗，确认后软删并刷新。 */
  quickDelete(event) {
    const id = event.currentTarget.dataset.id
    const item = this.data.rawItems.find(entry => entry.id === id)
    if (!id || !item) return
    wx.showModal({
      title: '删除这条能力？',
      content: `「${item.title || '未命名能力'}」会从当前简历移除，历史版本快照仍保留。`,
      confirmText: '删除',
      confirmColor: '#a83b35',
      success: res => {
        if (!res.confirm) return
        request(`/resume/items/${id}`, { method: 'DELETE' })
          .then(() => {
            wx.showToast({ title: '已删除', icon: 'success' })
            this.load({ silent: true })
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
        this.load({ silent: true })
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
            success: () => this.load({ silent: true }),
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
            this.load({ silent: true })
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
          importParseEngineText: data.parse_engine === 'AI' ? '外部 AI' : '本地规则',
          importResumeName: data.resume_name || this.data.currentResumeName || '当前简历',
          importResumeDeleted: !!data.resume_deleted,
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
      importResumeName: '',
      importResumeDeleted: false,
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
          importResumeName: '',
          importResumeDeleted: false,
        })
        wx.showToast({ title: `已导入 ${selected.length} 条`, icon: 'success' })
        this.load({ silent: true })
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
          content: '这里最多可以保存 3 份简历，切换后下方能力和版本都会同步切换。'
            + '每次保存或删除都会生成新的版本快照；点开版本可以查看当时的内容，历史报告继续引用旧快照，不会被改写。',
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
            this.load({ silent: true })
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
