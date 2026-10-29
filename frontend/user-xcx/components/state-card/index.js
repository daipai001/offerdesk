/**
 * 通用状态卡片：加载中、加载失败、空状态都复用这一套布局。
 * actionText 非空时显示可点击动作，点击后触发 action 事件。
 */
Component({
  properties: {
    title: { type: String, value: '' },
    description: { type: String, value: '' },
    actionText: { type: String, value: '' },
    dashed: { type: Boolean, value: true },
    /** 加载态：在标题上方显示转圈动画，用于页面切换/首屏读取。 */
    loading: { type: Boolean, value: false },
  },

  methods: {
    onActionTap() {
      this.triggerEvent('action')
    },
  },
})
