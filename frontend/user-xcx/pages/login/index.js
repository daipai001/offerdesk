// 登录页：微信登录 + 官方头像昵称填写 + 数据使用说明确认。
// 微信已不再通过 getUserProfile 返回真实资料，登录页直接用
// button open-type="chooseAvatar" 和 input type="nickname" 让用户主动填写。
const { request, upload, getTokens, saveTokens, assetUrl } = require('../../utils/request')
const { getStatusBarHeight } = require('../../utils/layout')
const profileCache = require('../../utils/profile-cache')

const AGREEMENT_VERSION = 'prd-2026-11'
const AGREEMENT_TEXT =
  'OfferDesk 只保存你主动提交的 JD、简历、投递与跟进记录，用于为你本人生成分析、匹配与提醒。' +
  '为提升解析效果，新账号默认开启外部 AI 解析：简历/JD 文本会在脱敏（姓名、手机、邮箱替换为占位符）后发送给外部模型服务。' +
  '你可以随时在「我的 → 数据与隐私」关闭外部 AI 解析；关闭后只使用本地规则，截图 OCR 和 AI 报告解读将不可用。' +
  '你也可以随时导出或删除数据。'

Page({
  data: {
    loggingIn: false,
    statusBarHeight: 20,
    profileVisible: false,
    avatarPath: '',
    nickname: '',
    // 用户是否真的改过昵称/头像：只有改过才写回后端，避免默认值覆盖旧资料
    nicknameDirty: false,
    avatarDirty: false,
    // WXML 不支持调用字符串方法，头像占位字在 JS 里算好
    nicknameInitial: '微',
  },

  onLoad() {
    this.setData({ statusBarHeight: getStatusBarHeight() })
    if (getTokens()) {
      wx.switchTab({ url: '/pages/today/index' })
    }
  },

  showAgreement() {
    wx.showModal({
      title: '隐私说明',
      content: AGREEMENT_TEXT,
      showCancel: false,
      confirmText: '我知道了',
    })
  },

  /** 点登录先弹底部资料确认，不直接发起登录。 */
  openLoginSheet() {
    if (this.data.loggingIn) return
    const cached = profileCache.read()
    // 本次已经手动改过就保留输入，否则优先回显上一次登录后的资料
    const nickname = this.data.nicknameDirty
      ? this.data.nickname
      : (cached.nickname || this.data.nickname || '微信用户')
    const avatarPath = this.data.avatarDirty
      ? this.data.avatarPath
      : (cached.avatarUrl ? assetUrl(cached.avatarUrl) : this.data.avatarPath)
    this.setData({
      profileVisible: true,
      nickname,
      avatarPath,
      nicknameInitial: nickname.trim() ? nickname.trim().slice(0, 1) : '微',
    })
  },

  closeLoginSheet() {
    if (this.data.loggingIn) return
    this.setData({ profileVisible: false })
  },

  /** 确认弹窗后正式开始微信登录，并把弹窗里的头像昵称一起保存。 */
  confirmLogin() {
    if (this.data.loggingIn) return
    const nickname = (this.data.nickname || '').trim() || '微信用户'
    this.setData({ nickname, profileVisible: false, loggingIn: true })

    const app = getApp()
    if (app.globalData.wechatMockLogin) {
      this.doLogin(app.globalData.mockLoginCode)
      return
    }

    wx.login({
      success: res => {
        if (!res.code) {
          this.fail('微信登录失败，请重试')
          return
        }
        this.doLogin(res.code)
      },
      fail: () => this.fail('微信登录不可用'),
    })
  },

  /** 官方头像选择：只拿本地临时文件，登录成功后再上传。 */
  onChooseAvatar(event) {
    this.setData({ avatarPath: event.detail.avatarUrl || '', avatarDirty: true })
  },

  /** 缓存里的旧头像可能已被新头像替换删除，加载失败时退回昵称首字占位。 */
  onAvatarError() {
    this.setData({ avatarPath: '', avatarDirty: false })
  },

  onNicknameInput(event) {
    const nickname = event.detail.value || ''
    this.setData({
      nickname,
      nicknameDirty: true,
      nicknameInitial: nickname.trim() ? nickname.trim().slice(0, 1) : '微',
    })
  },

  /**
   * 登录成功后只写回用户真正改过的字段：
   * - 没改昵称就不 PATCH，避免用默认「微信用户」覆盖「我的」里保存的昵称；
   * - 没选头像就不上传，后端已有头像保持不变；
   * - 最后统一拉一次 /me，把最新资料写入本地缓存，供下次登录回显。
   */
  saveLoginProfile() {
    const nickname = (this.data.nickname || '').trim()
    const avatarPath = this.data.avatarPath
    const tasks = []

    if (this.data.avatarDirty && avatarPath) {
      tasks.push(this.uploadAvatar(avatarPath).catch(err => {
        console.warn('avatar upload failed', err)
      }))
    }
    if (this.data.nicknameDirty && nickname) {
      tasks.push(request('/me/profile', {
        method: 'PATCH',
        data: { nickname, city: null },
      }).catch(err => {
        console.warn('profile save failed', err)
      }))
    }

    return Promise.all(tasks)
      .then(() => request('/me'))
      .then(me => profileCache.saveFromMe(me))
      .catch(err => {
        console.warn('profile cache refresh failed', err)
      })
  },

  /** 头像上传复用统一封装，access token 过期时自动刷新。 */
  uploadAvatar(filePath) {
    return upload('/me/avatar', filePath)
  },

  doLogin(code) {
    request('/auth/wechat/login', {
      method: 'POST',
      auth: false,
      data: { code, agreement_version: AGREEMENT_VERSION },
    })
      .then(data => {
        saveTokens({
          accessToken: data.access_token,
          refreshToken: data.refresh_token,
          expiresAt: Date.now() + Number(data.expires_in || 0) * 1000,
        })
        getApp().globalData.user = data.user || null
        if (data.user) {
          profileCache.saveFromMe(data.user)
        }
        const finish = () => {
          this.setData({
            loggingIn: false,
            profileVisible: false,
            avatarPath: '',
            nickname: '',
            nicknameDirty: false,
            avatarDirty: false,
          })
          wx.switchTab({ url: '/pages/today/index' })
        }
        this.saveLoginProfile().then(finish).catch(finish)
      })
      .catch(err => {
        console.error('login failed', err)
        let message = err.message || '登录失败'
        if (err.status >= 500 && getApp().globalData.wechatMockLogin) {
          message = '后端未就绪，请确认已用 local 配置启动'
        }
        this.fail(message)
      })
  },

  fail(message) {
    this.setData({ loggingIn: false })
    wx.showToast({ title: message, icon: 'none' })
  },
})
