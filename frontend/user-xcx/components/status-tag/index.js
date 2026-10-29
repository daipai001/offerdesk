/**
 * 状态/类型标签。
 * tone 支持 red / orange / blue / green / neutral；small 用于任务 badge。
 */
Component({
  properties: {
    text: { type: String, value: '' },
    tone: { type: String, value: 'neutral' },
    small: { type: Boolean, value: false },
  },
})
