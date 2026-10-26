// 我的：账号资料、头像昵称完善、提醒规则、数据导出与注销。
// 资料全部通过 /me、/me/profile、/me/avatar 读取和保存，不使用 mock 数据。
const { request, upload, getTokens, clearTokens, assetUrl } = require('../../utils/request')
const { getContentTop } = require('../../utils/layout')
const { syncTabBar } = require('../../utils/tabbar')

const WECHAT_TEXT = { GRANTED: '已授权', DENIED: '已拒绝', NOT_AUTHORIZED: '未授权' }
// 提醒开关关闭后再打开时，恢复 PRD 约定的默认阈值。
const REMINDER_DEFAULTS = { deadline_hours: 48, silent_days: 7, no_response_days: 21, thanks_hours: 2 }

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
    profileIncomplete: false,
    editNickname: '',
    editCity: '',
    editAvatar: '',
    avatarChanged: false, // 只有重新选头像时才上传
    saving: false,
    loading: true,
    loaded: false, // 首屏加载完成后切页只做静默刷新，避免内容闪一下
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
    this.loadMe({ silent: this.data.loaded })
  },

  onPullDownRefresh() {
    this.loadMe({ silent: true }).then(() => wx.stopPullDownRefresh())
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
    ])
      .then(([me, reminders, notification]) => {
        this.applyMe(me)
        this.applyReminderSettings(reminders)
        this.applyNotificationConfig(notification)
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
      profileIncomplete: !data.nickname || data.nickname === '体验用户',
      // 顶部资料卡直接编辑，不再依赖底部弹层。
      editNickname: data.nickname || '',
      editCity: data.city || '',
      editAvatar: avatarUrl,
      avatarChanged: false,
    })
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
    this.setData({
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
    request('/me/reminder-settings', { method: 'PATCH', data: payload })
      .then(settings => {
        this.applyReminderSettings(settings)
        wx.showToast({ title: '提醒设置已保存', icon: 'none' })
      })
      .catch(err => {
        this.loadReminderSettings()
        wx.showToast({ title: err.message || '保存失败', icon: 'none' })
      })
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

  /** 注销：确认后立即永久删除，不再保留冷静期。 */
  deleteAccount() {
    wx.showModal({
      title: '立即注销账号？',
      content: '账号与全部数据会立即永久删除，无法恢复。用同一个微信再登录会创建新账号。',
      confirmText: '永久删除',
      confirmColor: '#b3261e',
      success: res => {
        if (res.confirm) this.submitDeletion('确认注销')
      },
    })
  },

  submitDeletion(confirmText) {
    wx.showLoading({ title: '正在删除', mask: true })
    request('/me', { method: 'DELETE', data: { confirm_text: confirmText } })
      .then(() => {
        wx.hideLoading()
        clearTokens()
        wx.showToast({ title: '账号已删除', icon: 'success' })
        setTimeout(() => wx.reLaunch({ url: '/pages/login/index' }), 600)
      })
      .catch(err => {
        wx.hideLoading()
        if (err.status === 401) {
          clearTokens()
          wx.reLaunch({ url: '/pages/login/index' })
          return
        }
        wx.showToast({ title: err.message || '注销失败', icon: 'none' })
      })
  },

  /** 头像与资料编辑入口之外的画像页。 */
  goProfile() {
    wx.navigateTo({ url: '/pages/profile/index' })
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

  onCityInput(event) {
    this.setData({ editCity: event.detail.value })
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
