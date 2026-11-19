import { flushPromises, mount } from '@vue/test-utils'
import ElementPlus from 'element-plus'
import { beforeEach, describe, expect, it, vi } from 'vitest'

vi.mock('../utils/feedback', () => ({
  confirmAction: vi.fn().mockResolvedValue(true),
  notifySuccess: vi.fn(),
  notifyWarning: vi.fn()
}))

vi.mock('../stores/auth', () => ({
  can: () => true,
  setProfile: vi.fn()
}))

vi.mock('../api/rules', () => ({
  listRuleVersions: vi.fn(),
  getRuleVersion: vi.fn(),
  getRuleDiff: vi.fn(),
  createRuleDraft: vi.fn(),
  updateRuleDraft: vi.fn(),
  publishRuleVersion: vi.fn(),
  rollbackRuleVersion: vi.fn()
}))

import RulesView from './RulesView.vue'
import { listRuleVersions } from '../api/rules'

describe('RulesView', () => {
  beforeEach(() => {
    vi.clearAllMocks()
    listRuleVersions.mockResolvedValue({
      items: [{
        id: '1',
        version: 'v1',
        status: 'DRAFT',
        rule_count: 2,
        note: '',
        created_by: 'ops@example.com',
        created_at: '2026-11-19T10:00:00+08:00',
        published_at: null,
        updated_at: '2026-11-19T10:00:00+08:00'
      }],
      total: 1
    })
  })

  it('loads rule versions for the active type', async () => {
    const wrapper = mount(RulesView, { global: { plugins: [ElementPlus] } })
    await flushPromises()

    expect(listRuleVersions).toHaveBeenCalledWith('JOB_FAMILY')
    expect(wrapper.text()).toContain('v1')
    expect(wrapper.findAll('button').some((button) => button.text() === '发布')).toBe(true)
    wrapper.unmount()
  })
})
