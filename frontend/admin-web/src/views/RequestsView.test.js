import { flushPromises, mount } from '@vue/test-utils'
import ElementPlus from 'element-plus'
import { beforeEach, describe, expect, it, vi } from 'vitest'

vi.mock('../utils/feedback', () => ({
  confirmAction: vi.fn().mockResolvedValue(true),
  notifyInfo: vi.fn()
}))

vi.mock('../stores/auth', () => ({
  can: () => true,
  setProfile: vi.fn()
}))

vi.mock('../api/requests', () => ({
  listExports: vi.fn(),
  listDeletions: vi.fn(),
  getExport: vi.fn(),
  getDeletion: vi.fn(),
  retryExport: vi.fn(),
  deliverExport: vi.fn(),
  approveDeletion: vi.fn(),
  cancelDeletion: vi.fn()
}))

import RequestsView from './RequestsView.vue'
import { listDeletions, listExports } from '../api/requests'

describe('RequestsView', () => {
  beforeEach(() => {
    vi.clearAllMocks()
    listExports.mockResolvedValue({
      items: [{ id: '11', status: 'DONE', format: 'JSON', created_at: '2026-11-19T10:00:00+08:00' }],
      total: 1,
      next_cursor: null
    })
    listDeletions.mockResolvedValue({
      items: [{ id: '12', status: 'COOLING', created_at: '2026-11-19T10:00:00+08:00' }],
      total: 1,
      next_cursor: null
    })
  })

  it('loads exports and switches to deletion tickets', async () => {
    const wrapper = mount(RequestsView, { global: { plugins: [ElementPlus] } })
    await flushPromises()

    expect(listExports).toHaveBeenCalledWith(expect.objectContaining({ limit: 20 }))
    expect(wrapper.text()).toContain('11')

    await wrapper.findAll('.tab')[1].trigger('click')
    await flushPromises()

    expect(listDeletions).toHaveBeenCalledWith(expect.objectContaining({ limit: 20 }))
    expect(wrapper.text()).toContain('12')
    wrapper.unmount()
  })
})
