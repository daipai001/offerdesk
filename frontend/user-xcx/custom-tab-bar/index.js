// 自定义底部导航：图标与页面路径在这里集中配置。
// 各 Tab 页在 onShow 里通过 getTabBar().setData({ selected }) 同步高亮。
Component({
  data: {
    selected: 0,
    switching: false,
    list: [
      { pagePath: '/pages/today/index', text: '待办', icon: 'todo' },
      { pagePath: '/pages/applications/index', text: '台账', icon: 'ledger' },
      { pagePath: '/pages/insights/index', text: '看板', icon: 'chart' },
      { pagePath: '/pages/me/index', text: '我的', icon: 'me' },
    ],
  },

  lifetimes: {
    attached() {
      // 新页面首次创建 tabBar 时直接沿用当前选中项，避免先高亮第一个再跳到目标
      const app = getApp()
      const globalData = app && app.globalData
      if (globalData && typeof globalData.tabSelected === 'number') {
        this.setData({ selected: globalData.tabSelected })
      }
    },
  },

  methods: {
    /** 先让当前页淡出，再切 tab，目标页 onShow 时淡入并在间隙显示加载态。 */
    switchTab(event) {
      const index = Number(event.currentTarget.dataset.index)
      const item = this.data.list[index]
      if (!item || this.data.switching || index === this.data.selected) return

      this.setData({ switching: true, selected: index })
      const app = getApp()
      if (app && app.globalData) {
        // 记录切页时间与目标 tab，供目标页判断是否显示过渡遮罩
        app.globalData.tabSwitchAt = Date.now()
        app.globalData.tabSelected = index
      }

      const pages = getCurrentPages()
      const current = pages[pages.length - 1]
      if (current && current.setData) {
        current.setData({ pageAnim: 'leave' })
      }

      setTimeout(() => {
        wx.switchTab({
          url: item.pagePath,
          complete: () => this.setData({ switching: false }),
          // 切换失败时把当前页恢复显示
          fail: () => {
            if (current && current.setData) current.setData({ pageAnim: 'a' })
          },
        })
      }, 120)
    },
  },
})
