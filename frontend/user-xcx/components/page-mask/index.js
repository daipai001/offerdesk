/**
 * 切页过渡遮罩：显示旋转圆环和提示文案。
 * 由 tab 页在同步 tabBar 时控制 visible，遮罩底部避开 tabBar。
 */
Component({
  properties: {
    visible: { type: Boolean, value: false },
  },
})
