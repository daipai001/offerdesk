// 自定义导航栏布局：统一计算状态栏高度和内容起始位置。
// 内容起点优先对齐右上角胶囊按钮底部，取不到胶囊时退回“状态栏 + 44px”。
function getStatusBarHeight() {
  const info = wx.getWindowInfo ? wx.getWindowInfo() : wx.getSystemInfoSync()
  return (info && info.statusBarHeight) || 20
}

function getContentTop() {
  if (wx.getMenuButtonBoundingClientRect) {
    const menu = wx.getMenuButtonBoundingClientRect()
    if (menu && menu.bottom > 0) {
      return menu.bottom + 4
    }
  }
  return getStatusBarHeight() + 44
}

module.exports = {
  getStatusBarHeight,
  getContentTop,
}
