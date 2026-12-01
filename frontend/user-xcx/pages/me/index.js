// 我的：账号资料、头像昵称完善、提醒规则、数据导出与注销。
// 资料全部通过 /me、/me/profile、/me/avatar 读取和保存，不使用 mock 数据。
const { request, upload, getTokens, clearTokens, assetUrl } = require('../../utils/request')
const profileCache = require('../../utils/profile-cache')
const { getContentTop } = require('../../utils/layout')
const { syncTabBar } = require('../../utils/tabbar')
const { regionTextOf } = require('../../utils/region')

const WECHAT_TEXT = { GRANTED: '已授权', DENIED: '已拒绝', NOT_AUTHORIZED: '未授权' }
// 提醒开关关闭后再打开时，恢复 PRD 约定的默认阈值。
const REMINDER_DEFAULTS = { deadline_hours: 48, silent_days: 7, no_response_days: 21, thanks_hours: 2 }
const HOUR_LABELS = Array.from({ length: 24 }, (_, hour) => `${hour}:00`)

/** 注销前重新取一次微信 code，用于后端二次认证。 */
function loginCode() {
  return new Promise((resolve, reject) => {
    wx.login({
      success(res) {
        if (res.code) resolve(res.code)
        else reject(new Error('微信登录失败，请稍后重试'))
      },
      fail() {
        reject(new Error('微信登录失败，请稍后重试'))
      },
    })
  })
}

Page({
  data: {
    contentTop: 64,
    pageAnim: 'a', // 'a' / 'b' 交替触发页面淡入动画
    transitionMask: false, // 切页间隙的加载遮罩
    nickname: '',
    avatarUrl: '',
    avatarInitial: '我',
    city: '',
    wechatText: '未授权',
    quotaLeft: 0,
    tasksToday: 0,
    jobs: 0,
    reminders: [
      { key: 'deadline', field: 'deadline_hours', defaultValue: 48, label: '截止前 48 小时', desc: '防止错过投递/笔试截止', on: true },
      { key: 'silent', field: 'silent_days', defaultValue: 7, label: '已投 7 天无变化', desc: '提醒一次，未处理顺延一天', on: true },
      { key: 'noResponse', field: 'no_response_days', defaultValue: 21, label: '21 天无回应', desc: '确认是否归档或重新激活', on: true },
      { key: 'thanks', field: 'thanks_hours', defaultValue: 2, label: '面试后 2 小时', desc: '感谢信或询问结果', on: true },
    ],
    wechatReminder: true,
    subscribeEnabled: false,
    subscribeTemplateId: '',
    desensitize: true,
    aiConsent: false,
    hourLabels: HOUR_LABELS,
    dailyLimitLabels: ['每天 1 条', '每天 2 条'],
    dailyLimitIndex: 1,
    quietStartIndex: 22,
    quietEndIndex: 8,
    reviewHourIndex: 9,
    profileIncomplete: false,
    editNickname: '',
    editCity: '',
    editAvatar: '',
    avatarChanged: false, // 只有重新选头像时才上传
    saving: false,
    loading: true,
    loaded: false, // 首屏加载完成后切页只做静默刷新，避免内容闪一下
    deletionPending: false,
    deletionRequestedAt: '',
    deletionPurgeAt: '',
  },

  onLoad() {
    this.setData({ contentTop: getContentTop() })
  },

  onShow() {
    syncTabBar(this, 3)
    // 每次进入页面重播一次淡入过渡，让 tab 切换更平滑
    this.setData({ pageAnim: this.data.pageAnim === 'a' ? 'b' : 'a' })
    if (!getTokens()) {
      wx.reLaunch({ url: '/pages/login/index' })
      return
    }
    const focusAi = wx.getStorageSync('offerdesk.focusAiSetting')
    if (focusAi) wx.removeStorageSync('offerdesk.focusAiSetting')
    this.loadMe({ silent: this.data.loaded }).then(() => {
      if (!focusAi) return
      setTimeout(() => {
        wx.pageScrollTo({ selector: '#aiSetting', duration: 300 })
      }, 120)
    })
  },

  onPullDownRefresh() {
    this.loadMe({ silent: true }).then(() => wx.stopPullDownRefresh())
  },

  onUnload() {
    if (this.reminderSaveTimer) clearTimeout(this.reminderSaveTimer)
  },

  /**
   * 并行读取资料、提醒规则和订阅消息配置。
   * silent=true 时保留当前内容刷新，只在首屏展示骨架屏。
   */
  loadMe(options) {
    const silent = Boolean(options && options.silent)
    if (!silent) {
      this.setData({ loading: true })
    }
    return Promise.all([
      request('/me'),
      request('/me/reminder-settings'),
      request('/notifications/config'),
      request('/me/deletion'),
    ])
      .then(([me, reminders, notification, deletion]) => {
        this.applyMe(me)
        this.applyReminderSettings(reminders)
        this.applyNotificationConfig(notification)
        this.applyDeletion(deletion)
        this.setData({ loading: false, loaded: true })
      })
      .catch(err => {
        this.setData({ loading: false })
        if (err.status === 401) {
          clearTokens()
          wx.reLaunch({ url: '/pages/login/index' })
          return
        }
        wx.showToast({ title: err.message || '加载失败', icon: 'none' })
      })
  },

  applyDeletion(data) {
    const pending = data && data.status === 'PENDING_DELETE'
    this.setData({
      deletionPending: pending,
      deletionRequestedAt: pending ? String(data.requested_at || '').slice(0, 10) : '',
      deletionPurgeAt: pending ? String(data.purge_at || '').slice(0, 10) : '',
    })
  },

  cancelDeletion() {
    wx.showModal({
      title: '撤销注销',
      content: '撤销后账号会恢复到注销前状态，确认继续？',
      confirmText: '撤销',
      success: res => {
        if (!res.confirm) return
        request('/me/deletion/cancel', { method: 'POST' })
          .then(() => {
            wx.showToast({ title: '已撤销注销', icon: 'success' })
            this.loadMe({ silent: true })
          })
          .catch(err => wx.showToast({ title: err.message || '撤销失败', icon: 'none' }))
      },
    })
  },

  applyMe(data) {
    const nickname = data.nickname || '同学'
    const avatarUrl = assetUrl(data.avatar_url)
    const notice = data.notice || {}
    this.setData({
      nickname,
      avatarUrl,
      avatarInitial: nickname.slice(0, 1),
      city: data.city || '',
      wechatText: WECHAT_TEXT[notice.wechat] || '未授权',
      quotaLeft: notice.quota_left || 0,
      tasksToday: data.counts ? data.counts.tasks_today : 0,
      jobs: data.counts ? data.counts.jobs : 0,
      desensitize: data.desensitize_before_parse !== false,
      aiConsent: data.ai_consent === true,
      profileIncomplete: !data.nickname || data.nickname === '体验用户',
      // 顶部资料卡直接编辑，不再依赖底部弹层。
      editNickname: data.nickname || '',
      editCity: data.city || '',
      editAvatar: avatarUrl,
      avatarChanged: false,
    })
    // 每次拿到最新 /me 资料都更新登录页缓存，退出后下一次登录可原样回显。
    profileCache.saveFromMe(data)
  },

  /** 订阅消息配置由后端下发，模板 ID 不在前端硬编码。 */
  applyNotificationConfig(config) {
    const data = config || {}
    this.setData({
      subscribeEnabled: !!data.enabled,
      subscribeTemplateId: data.template_id || '',
    })
  },

  /** 把后端提醒规则映射成四个开关；0 表示该项已关闭。 */
  applyReminderSettings(settings) {
    const data = settings || {}
    // 没有微信授权记录时，即使后端默认开启也不把开关显示为已开，避免用户误以为能收到推送。
    const authorized = this.data.wechatText === '已授权' || Number(this.data.quotaLeft) > 0
    const quiet = data.quiet || {}
    this.setData({
      dailyLimitIndex: Math.max(0, Math.min(1, Number(data.daily_limit || 2) - 1)),
      quietStartIndex: Math.max(0, Math.min(23, Number(quiet.start == null ? 22 : quiet.start))),
      quietEndIndex: Math.max(0, Math.min(23, Number(quiet.end == null ? 8 : quiet.end))),
      reviewHourIndex: Math.max(0, Math.min(23, Number(data.review_hour == null ? 9 : data.review_hour))),
      reminders: [
        {
          key: 'deadline',
          field: 'deadline_hours',
          defaultValue: REMINDER_DEFAULTS.deadline_hours,
          label: `截止前 ${data.deadline_hours || REMINDER_DEFAULTS.deadline_hours} 小时`,
          desc: '防止错过投递/笔试截止',
          on: data.deadline_hours > 0,
        },
        {
          key: 'silent',
          field: 'silent_days',
          defaultValue: REMINDER_DEFAULTS.silent_days,
          label: `已投 ${data.silent_days || REMINDER_DEFAULTS.silent_days} 天无变化`,
          desc: '提醒一次，未处理顺延一天',
          on: data.silent_days > 0,
        },
        {
          key: 'noResponse',
          field: 'no_response_days',
          defaultValue: REMINDER_DEFAULTS.no_response_days,
          label: `${data.no_response_days || REMINDER_DEFAULTS.no_response_days} 天无回应`,
          desc: '确认是否归档或重新激活',
          on: data.no_response_days > 0,
        },
        {
          key: 'thanks',
          field: 'thanks_hours',
          defaultValue: REMINDER_DEFAULTS.thanks_hours,
          label: `面试后 ${data.thanks_hours || REMINDER_DEFAULTS.thanks_hours} 小时`,
          desc: '感谢信或询问结果',
          on: data.thanks_hours > 0,
        },
      ],
      wechatReminder: !!data.wechat_enabled && authorized,
    })
  },

  /** 切换提醒项后重新拉取，保证开关与服务端一致。 */
  loadReminderSettings() {
    return request('/me/reminder-settings')
      .then(settings => this.applyReminderSettings(settings))
      .catch(err => wx.showToast({ title: err.message || '提醒规则加载失败', icon: 'none' }))
  },

  /** 从「我的」重新打开今天页的新手引导卡。 */
  reopenGuide() {
    wx.setStorageSync('offerdesk.guideHidden', false)
    wx.setStorageSync('offerdesk.guideForce', true)
    wx.switchTab({ url: '/pages/today/index' })
  },

  /** 提醒开关：关闭写 0，重新打开恢复默认阈值，保存后以服务端结果为准。 */
  toggleReminder(event) {
    const index = Number(event.currentTarget.dataset.index)
    const item = this.data.reminders[index]
    if (!item) return
    const payload = {}
    payload[item.field] = item.on ? 0 : item.defaultValue
    const reminders = this.data.reminders.slice()
    reminders[index] = Object.assign({}, item, { on: !item.on })
    this.setData({ reminders })
    this.saveReminderSettings(payload)
  },

  /**
   * 微信推送开关：
   * 关闭只改 wechat_enabled；开启前必须先拿到一次 wx.requestSubscribeMessage 授权。
   */
  toggleWechatReminder() {
    if (this.data.wechatReminder) {
      this.setData({ wechatReminder: false })
      this.saveReminderSettings({ wechat_enabled: false })
      return
    }
    if (!this.data.subscribeEnabled || !this.data.subscribeTemplateId) {
      wx.showToast({ title: '服务端未配置订阅消息模板', icon: 'none' })
      return
    }
    this.requestSubscribeMessage()
      .then(() => request('/notifications/consent', {
        method: 'POST',
        data: { template_id: this.data.subscribeTemplateId, status: 'GRANTED' },
      }))
      .then(() => request('/me/reminder-settings', {
        method: 'PATCH',
        data: { wechat_enabled: true },
      }))
      .then(settings => {
        this.applyReminderSettings(settings)
        wx.showToast({ title: '微信提醒已开启', icon: 'success' })
        this.loadMe()
      })
      .catch(err => wx.showToast({ title: err.message || '授权失败', icon: 'none' }))
  },

  /** 订阅授权必须在用户点击事件里拉起，模板 ID 来自后端配置接口。 */
  requestSubscribeMessage() {
    const templateId = this.data.subscribeTemplateId
    return new Promise((resolve, reject) => {
      wx.requestSubscribeMessage({
        tmplIds: [templateId],
        success(res) {
          if (res[templateId] === 'accept') {
            resolve()
            return
          }
          reject(new Error('未允许微信提醒'))
        },
        fail(err) {
          reject(new Error(err.errMsg || '订阅授权失败'))
        },
      })
    })
  },

  saveReminderSettings(payload) {
    this.pendingReminderPatch = Object.assign({}, this.pendingReminderPatch, payload)
    if (this.reminderSaveTimer) clearTimeout(this.reminderSaveTimer)
    this.reminderSaveTimer = setTimeout(() => this.flushReminderSettings(), 250)
  },

  /** 串行提交合并后的设置，避免快速切换时旧响应覆盖新状态。 */
  flushReminderSettings() {
    if (this.reminderSaving) return
    const payload = this.pendingReminderPatch
    this.pendingReminderPatch = null
    if (!payload || !Object.keys(payload).length) return
    this.reminderSaving = true
    request('/me/reminder-settings', { method: 'PATCH', data: payload })
      .then(settings => {
        this.applyReminderSettings(settings)
        wx.showToast({ title: '提醒设置已保存', icon: 'none' })
      })
      .catch(err => {
        this.loadReminderSettings()
        wx.showToast({ title: err.message || '保存失败', icon: 'none' })
      })
      .then(() => {
        this.reminderSaving = false
        if (this.pendingReminderPatch) this.flushReminderSettings()
      })
  },

  onDailyLimitChange(event) {
    const index = Number(event.detail.value)
    this.setData({ dailyLimitIndex: index })
    this.saveReminderSettings({ daily_limit: index + 1 })
  },

  onQuietStartChange(event) {
    const index = Number(event.detail.value)
    this.setData({ quietStartIndex: index })
    this.saveReminderSettings({
      quiet: { start: index, end: this.data.quietEndIndex },
    })
  },

  onQuietEndChange(event) {
    const index = Number(event.detail.value)
    this.setData({ quietEndIndex: index })
    this.saveReminderSettings({
      quiet: { start: this.data.quietStartIndex, end: index },
    })
  },

  onReviewHourChange(event) {
    const index = Number(event.detail.value)
    this.setData({ reviewHourIndex: index })
    this.saveReminderSettings({ review_hour: index })
  },

  /** 脱敏开关持久化到 users.desensitize_before_parse，影响岗位与简历解析入口。 */
  toggleDesensitize() {
    const next = !this.data.desensitize
    this.setData({ desensitize: next })
    request('/me/privacy', {
      method: 'PATCH',
      data: { desensitize_before_parse: next },
    })
      .then(me => this.applyMe(me))
      .catch(err => {
        this.setData({ desensitize: !next })
        wx.showToast({ title: err.message || '保存失败', icon: 'none' })
      })
  },

  /** 查看哪些功能使用 AI、哪些使用规则。 */
  openAiInfo() {
    wx.navigateTo({ url: '/pages/ai-features/index' })
  },

  /** 外部 AI 必须先获得用户明确授权；关闭后所有 AI 入口退回本地规则或提示开启。 */
  toggleAiConsent() {
    const next = !this.data.aiConsent
    wx.showModal({
      title: next ? '开启外部 AI 解析？' : '关闭外部 AI 解析？',
      content: next
        ? '开启后，岗位 JD、简历文本和截图可能发送给外部模型服务。你可以随时在这里关闭。'
        : '关闭后，岗位/简历解析只使用本地规则，AI 报告解读和截图 OCR 将不可用。',
      confirmText: next ? '同意开启' : '确认关闭',
      confirmColor: next ? '#151515' : '#a83b35',
      success: res => {
        if (!res.confirm) return
        request('/me/privacy', {
          method: 'PATCH',
          data: { ai_consent: next },
        })
          .then(me => {
            this.applyMe(me)
            wx.showToast({ title: next ? '外部 AI 已开启' : '外部 AI 已关闭', icon: 'none' })
          })
          .catch(err => wx.showToast({ title: err.message || '保存失败', icon: 'none' }))
      },
    })
  },

  /** 右上角更多菜单：退出登录会撤销 refresh_token 并清空本地登录态。 */
  showMore() {
    wx.showActionSheet({
      itemList: ['退出登录'],
      success: () => {
        wx.showModal({
          title: '退出登录',
          content: '退出后需要重新微信登录，本地数据不会被删除。',
          confirmText: '退出',
          confirmColor: '#b3261e',
          success: res => {
            if (!res.confirm) return
            const tokens = getTokens()
            const logout = tokens && tokens.refreshToken
              ? request('/auth/logout', {
                method: 'POST',
                auth: false,
                data: { refresh_token: tokens.refreshToken },
              })
              : Promise.resolve()
            // 即使撤销请求失败，也要清掉本地令牌，避免卡在已退出状态。
            logout.catch(() => {}).then(() => {
              clearTokens()
              wx.reLaunch({ url: '/pages/login/index' })
            })
          },
        })
      },
    })
  },

  /** 导出独立成页，包含格式选择、生成和下载结果。 */
  exportData() {
    wx.navigateTo({ url: '/pages/export/index' })
  },

  /** 注销：必须手动输入固定短语“确认注销”，再做一次最终确认。 */
  deleteAccount() {
    wx.showModal({
      title: '注销账号',
      editable: true,
      placeholderText: '请输入「确认注销」',
      content: '',
      confirmText: '继续',
      confirmColor: '#b3261e',
      success: res => {
        if (!res.confirm) return
        const text = (res.content || '').trim()
        if (text !== '确认注销') {
          wx.showToast({ title: '请输入「确认注销」四个字', icon: 'none' })
          return
        }
        wx.showModal({
          title: '最后确认',
          content: '账号与全部数据会立即永久删除，无法恢复。',
          confirmText: '永久删除',
          confirmColor: '#b3261e',
          success: final => {
            if (final.confirm) this.submitDeletion(text)
          },
        })
      },
    })
  },

  async submitDeletion(confirmText) {
    wx.showLoading({ title: '正在验证身份', mask: true })
    try {
      const code = await loginCode()
      const step = await request('/me/deletion/step-up', {
        method: 'POST',
        data: { code },
      })
      wx.showLoading({ title: '正在删除', mask: true })
      await request('/me', {
        method: 'DELETE',
        data: { confirm_text: confirmText, step_up_token: step.token },
      })
      wx.hideLoading()
      clearTokens()
      profileCache.clear()
      wx.showToast({ title: '账号已删除', icon: 'success' })
      setTimeout(() => wx.reLaunch({ url: '/pages/login/index' }), 600)
    } catch (err) {
      wx.hideLoading()
      if (err.status === 401) {
        clearTokens()
        wx.reLaunch({ url: '/pages/login/index' })
        return
      }
      wx.showToast({ title: err.message || '注销失败', icon: 'none' })
    }
  },

  /** 头像与资料编辑入口之外的画像页。 */
  goProfile() {
    wx.navigateTo({ url: '/pages/profile/index' })
  },

  goCareer() {
    wx.navigateTo({ url: '/pages/career/index' })
  },

  /** 进入能力库，管理项目、技能证据与简历导入。 */
  goResume() {
    wx.navigateTo({ url: '/pages/resume/index' })
  },

  onChooseAvatar(event) {
    this.setData({ editAvatar: event.detail.avatarUrl, avatarChanged: true })
  },

  onNicknameInput(event) {
    this.setData({ editNickname: event.detail.value })
  },

  onCityRegionChange(event) {
    const region = regionTextOf(event.detail.value)
    if (!region) return
    this.setData({ editCity: region })
  },

  saveProfile() {
    if (this.data.saving) return
    const nickname = (this.data.editNickname || '').trim()
    if (!nickname) {
      wx.showToast({ title: '请填写昵称', icon: 'none' })
      return
    }

    this.setData({ saving: true })
    const uploadTask = this.data.avatarChanged
      ? this.uploadAvatar(this.data.editAvatar)
      : Promise.resolve()

    uploadTask
      .then(() => request('/me/profile', {
        method: 'PATCH',
        data: { nickname, city: (this.data.editCity || '').trim() },
      }))
      .then(data => {
        this.applyMe(data)
        this.setData({ saving: false, avatarChanged: false })
        wx.showToast({ title: '资料已保存', icon: 'success' })
      })
      .catch(err => {
        this.setData({ saving: false })
        if (err.status === 401) {
          clearTokens()
          wx.reLaunch({ url: '/pages/login/index' })
          return
        }
        wx.showToast({ title: err.message || '保存失败', icon: 'none' })
      })
  },

  /** 头像上传复用统一封装，access token 过期时自动刷新。 */
  uploadAvatar(filePath) {
    return upload('/me/avatar', filePath)
  },
})
