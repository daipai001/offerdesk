/**
 * 岗位匹配卡：选中一个岗位后，展示已具备能力、缺口和下一步动作。
 * 页面只负责取数，组件只负责展示和抛事件，避免方向页和选岗页各写一套。
 */
Component({
  options: {
    styleIsolation: 'apply-shared',
  },

  properties: {
    job: { type: Object, value: {} },
    matched: { type: Array, value: [] },
    gaps: { type: Array, value: [] },
    gapMoreCount: { type: Number, value: 0 },
    score: { type: String, value: '' },
    loading: { type: Boolean, value: false },
    error: { type: String, value: '' },
    busy: { type: Boolean, value: false },
    busyAction: { type: String, value: '' },
  },

  methods: {
    onAction(event) {
      const action = event.currentTarget.dataset.action
      if (!action) return
      this.triggerEvent('action', { action })
    },

    onView() {
      this.triggerEvent('view')
    },
  },
})
