/**
 * 通用骨架屏组件。
 * 用法：variant 取 today / list / board / profile，页面用 wx:if 在首屏加载时展示。
 */
Component({
  properties: {
    variant: { type: String, value: 'list' },
  },

  data: {
    items: [1, 2, 3, 4],
  },
})
