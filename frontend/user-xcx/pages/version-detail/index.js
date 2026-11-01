const { request, getTokens, clearTokens } = require('../../utils/request')
const { getContentTop } = require('../../utils/layout')

const CATEGORY_LABELS = { PROJECT: '项目', INTERNSHIP: '实习', SKILL: '技能', AWARD: '奖项' }

function categoryLabel(category) {
  return CATEGORY_LABELS[category] || '项目'
}

function itemTags(item) {
  return (item.skill_tags || []).filter(Boolean)
}

function versionDate(value) {
  const text = String(value || '')
  return text ? text.slice(0, 10) : '时间未知'
}

Page({
  data: {
    contentTop: 20,
    loading: true,
    error: '',
    id: '',
    busy: false,
    previewMode: false,
    detail: {
      id: '',
      name: '',
      isDefault: false,
      itemCount: 0,
      createdText: '',
      items: [],
    },
  },

  onLoad(options) {
    this.setData({
      id: options.id || '',
      contentTop: getContentTop(),
      previewMode: options.mode === 'preview',
    })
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
      this.setData({ loading: false, error: '版本不存在' })
      return Promise.resolve()
    }
    this.setData({ loading: true, error: '' })
    return request(`/resume/versions/${id}`)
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
          loading: false,
          detail: {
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
        if (err.status === 401) {
          clearTokens()
          wx.reLaunch({ url: '/pages/login/index' })
          return
        }
        this.setData({ loading: false, error: err.message || '版本内容加载失败' })
      })
  },

  goBack() {
    if (getCurrentPages().length > 1) {
      wx.navigateBack()
    } else {
      wx.reLaunch({ url: '/pages/resume/index' })
    }
  },

  switchVersion() {
    if (this.data.busy) return
    const detail = this.data.detail
    this.setData({ busy: true })
    request(`/resume/versions/${detail.id}/switch`, { method: 'POST' })
      .then(() => {
        wx.showToast({ title: `已切换到 ${detail.name}`, icon: 'none' })
        setTimeout(() => this.goBack(), 450)
      })
      .catch(err => {
        this.setData({ busy: false })
        if (err.status === 401) {
          clearTokens()
          wx.reLaunch({ url: '/pages/login/index' })
          return
        }
        wx.showToast({ title: err.message || '切换失败', icon: 'none' })
      })
  },

  deleteVersion() {
    if (this.data.busy) return
    const detail = this.data.detail
    wx.showModal({
      title: `删除 ${detail.name}？`,
      content: '删除后该版本会归档，历史报告仍然保留。',
      confirmText: '删除',
      confirmColor: '#a83b35',
      success: res => {
        if (!res.confirm) return
        this.setData({ busy: true })
        request(`/resume/versions/${detail.id}`, { method: 'DELETE' })
          .then(() => {
            wx.showToast({ title: '版本已删除', icon: 'success' })
            setTimeout(() => this.goBack(), 450)
          })
          .catch(err => {
            this.setData({ busy: false })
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
})
