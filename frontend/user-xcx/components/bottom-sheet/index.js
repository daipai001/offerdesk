/**
 * 通用底部弹层。
 * 父页面通过 visible 控制显示，通过 bind:close 接收关闭事件；内容放在默认 slot 中。
 *
 * 打开时先挂载节点，下一帧再加 show 类显示；关闭时稍后销毁节点。
 * 不使用 transform 滑入，避免合成层让弹层里的长文本、输入框发虚。
 */
Component({
  options: {
    multipleSlots: true,
    styleIsolation: 'apply-shared',
  },

  properties: {
    visible: { type: Boolean, value: false },
    title: { type: String, value: '' },
    closeText: { type: String, value: '关闭' },
    /** 长内容用原生 scroll-view 滚动：隐藏滚动条，文字渲染更稳定 */
    scrollable: { type: Boolean, value: false },
    scrollHeight: { type: String, value: 'calc(88vh - 160rpx)' },
  },

  data: {
    mounted: false,
    show: false,
  },

  observers: {
    visible(value) {
      if (value) {
        this.openSheet()
      } else {
        this.closeSheet()
      }
    },
  },

  lifetimes: {
    detached() {
      if (this.closeTimer) clearTimeout(this.closeTimer)
    },
  },

  methods: {
    openSheet() {
      if (this.closeTimer) {
        clearTimeout(this.closeTimer)
        this.closeTimer = null
      }
      if (this.data.mounted) {
        if (!this.data.show) this.setData({ show: true })
        return
      }
      this.setData({ mounted: true, show: false })
      const start = () => {
        if (this.data.mounted) this.setData({ show: true })
      }
      if (wx.nextTick) {
        wx.nextTick(start)
      } else {
        setTimeout(start, 20)
      }
    },

    closeSheet() {
      if (!this.data.mounted) return
      this.setData({ show: false })
      if (this.closeTimer) clearTimeout(this.closeTimer)
      this.closeTimer = setTimeout(() => {
        this.closeTimer = null
        this.setData({ mounted: false })
      }, 80)
    },

    onMaskTap() {
      this.triggerEvent('close')
    },

    onCloseTap() {
      this.triggerEvent('close')
    },

    // 阻止点击弹层内容时冒泡到遮罩
    noop() {},
  },
})
