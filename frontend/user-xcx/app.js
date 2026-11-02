// 小程序入口：只保存全局用户信息与微信登录模式，页面数据都由各自 API 拉取。
App({
  globalData: {
    user: null,
    // 已接入真实微信登录：发送 wx.login 的真实 code。
    // 仅在完全离线联调时才改成 true，并同步把后端 mock-login 打开。
    wechatMockLogin: false,
    mockLoginCode: 'mock_local_dev',
  },

  onLaunch() {
    console.info('OfferDesk 启动')
    // 体验版/正式版接口域名仍是占位时，启动即弹窗拦截，避免请求打到 example.com
    const { CONFIG_ERROR } = require('./config/index')
    if (CONFIG_ERROR) {
      wx.showModal({
        title: '接口域名未配置',
        content: CONFIG_ERROR,
        showCancel: false,
      })
    }
  },
})
