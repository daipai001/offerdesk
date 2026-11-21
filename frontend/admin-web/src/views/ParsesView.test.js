import { flushPromises, mount } from '@vue/test-utils'
import ElementPlus from 'element-plus'
import { beforeEach, describe, expect, it, vi } from 'vitest'

vi.mock('../utils/feedback', () => ({
  confirmAction: vi.fn().mockResolvedValue(true),
  notifySuccess: vi.fn(),
  notifyInfo: vi.fn()
}))

vi.mock('../stores/auth', () => ({
  can: () => true,
  setProfile: vi.fn()
}))

vi.mock('../api/parses', () => ({
  listParses: vi.fn(),
  getParse: vi.fn(),
  retryParse: vi.fn(),
  switchToRuleMode: vi.fn()
}))

import ParsesView from './ParsesView.vue'
import { listParses } from '../api/parses'

describe('ParsesView', () => {
  beforeEach(() => {
    vi.clearAllMocks()
    listParses.mockResolvedValue({
      items: [{
        id: '11',
        user_id: '58',
        job_id: '7',
        engine: 'RULE',
        status: 'DONE',
        latency_ms: 120,
        error_type: null,
        created_at: '2026-11-21T10:00:00+08:00'
      }],
      total: 1,
      next_cursor: null
    })
  })

  it('loads parse tasks', async () => {
    const wrapper = mount(ParsesView, { global: { plugins: [ElementPlus] } })
    await flushPromises()

    expect(listParses).toHaveBeenCalledWith(expect.objectContaining({ limit: 20, offset: 0 }))
    expect(wrapper.text()).toContain('规则')
    expect(wrapper.text()).toContain('11')
    wrapper.unmount()
  })
})
