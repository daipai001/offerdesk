// tabBar 同步与切页过渡：统一处理 tab 高亮，并在切页间隙显示加载遮罩。
// 目标页 onShow 调用 syncTabBar(this, index) 即可，四个 tab 页共用。
function syncTabBar(page, selected) {
  const tabBar = page && typeof page.getTabBar === 'function' ? page.getTabBar() : null
  if (tabBar) tabBar.setData({ selected })

  // tabBar 切页时会记录时间戳，1.5 秒内到达的目标页显示「正在加载」遮罩。
  // 遮罩放在页面自身而不是 tabBar 里，首次进入页面也能立即显示。
  const app = getApp()
  const globalData = app && app.globalData ? app.globalData : null
  // 记录当前 tab，后续首次创建 tabBar 时直接沿用，避免高亮先闪到第一项
  if (globalData) globalData.tabSelected = selected
  const switchedAt = globalData ? globalData.tabSwitchAt : 0
  if (switchedAt && Date.now() - switchedAt < 1500) {
    globalData.tabSwitchAt = 0
    page.setData({ transitionMask: true })
    if (page.maskTimer) clearTimeout(page.maskTimer)
    page.maskTimer = setTimeout(() => {
      page.maskTimer = null
      page.setData({ transitionMask: false })
    }, 460)
  }
  return tabBar
}

module.exports = {
  syncTabBar,
}
