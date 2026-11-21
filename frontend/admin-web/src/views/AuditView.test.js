import { flushPromises, mount } from '@vue/test-utils'
import ElementPlus from 'element-plus'
import { beforeEach, describe, expect, it, vi } from 'vitest'

vi.mock('../stores/auth', () => ({
  can: () => true,
  setProfile: vi.fn()
}))

vi.mock('../api/audit', () => ({
  listAudit: vi.fn(),
  getAudit: vi.fn(),
  exportAuditCsv: vi.fn()
}))

import AuditView from './AuditView.vue'
import { listAudit } from '../api/audit'

describe('AuditView', () => {
  beforeEach(() => {
    vi.clearAllMocks()
    listAudit.mockResolvedValue({
      items: [{
        id: '1',
        created_at: '2026-11-21T10:00:00+08:00',
        actor: 'ops@example.com',
        admin_role: 'OPS_ADMIN',
        action: 'ADMIN_LOGIN',
        resource_type: 'ADMIN',
        resource_id: null,
        user_id: null,
        request_id: 'req_1',
        ip: '127.0.0.1',
        result: 'SUCCESS',
        meta: { ok: true }
      }],
      total: 1,
      next_cursor: null
    })
  })

  it('loads the first audit page', async () => {
    const wrapper = mount(AuditView, { global: { plugins: [ElementPlus] } })
    await flushPromises()

    expect(listAudit).toHaveBeenCalledWith(expect.objectContaining({ limit: 20, offset: 0 }))
    expect(wrapper.text()).toContain('ADMIN_LOGIN')
    wrapper.unmount()
  })
})
