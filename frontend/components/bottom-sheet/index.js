/**
 * 通用底部弹层。
 * 父页面通过 visible 控制显示，通过 bind:close 接收关闭事件；内容放在默认 slot 中。
 *
 * 采用「两阶段渲染」：打开时先挂载节点，下一帧再加 show 类触发滑入；
 * 关闭时先播放滑出，动画结束后销毁节点。这样弹层里的原生组件（textarea 等）
 * 不会在隐藏状态一直挂在页面上，避免整页被合成层弄糊。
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
      }, 340)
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
