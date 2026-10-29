/**
 * 外部 AI 相关的前端提示。
 * 后端未授权时返回 50301，并带有「尚未开启外部 AI 解析」提示。
 */
function isAiConsentError(err) {
  if (!err) return false
  if (err.code === 50304) return true
  if (err.code !== 50301) return false
  const message = err.message || ''
  return message.indexOf('外部 AI 解析') >= 0 || message.indexOf('授权') >= 0
}

function showAiConsentPrompt() {
  wx.showModal({
    title: '需要开启外部 AI',
    content: '这个功能需要外部 AI 解析。请到「我的 → 数据与隐私」打开“外部 AI 解析”后再试。',
    cancelText: '关闭',
    confirmText: '去开启',
    success: res => {
      if (res.confirm) {
        wx.setStorageSync('offerdesk.focusAiSetting', true)
        wx.switchTab({ url: '/pages/me/index' })
      }
    },
  })
}

module.exports = {
  isAiConsentError,
  showAiConsentPrompt,
}
