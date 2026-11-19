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

vi.mock('../api/users', () => ({
  listUsers: vi.fn(),
  getUser: vi.fn(),
  updateUserStatus: vi.fn(),
  createExport: vi.fn(),
  createDeletion: vi.fn()
}))

import UsersView from './UsersView.vue'
import { getUser, listUsers } from '../api/users'

describe('UsersView', () => {
  beforeEach(() => {
    vi.clearAllMocks()
    listUsers.mockResolvedValue({
      items: [{
        id: '58',
        name: '测试用户',
        openid_masked: 'o***8',
        status: 'ACTIVE',
        external_parse_consent: true,
        wechat_consent: false,
        jobs_count: 3,
        applications_count: 2,
        created_at: '2026-11-19T10:00:00+08:00',
        last_active_at: '2026-11-19T11:00:00+08:00'
      }],
      total: 1,
      next_cursor: null
    })
    getUser.mockResolvedValue({ id: '58', nickname: '测试用户', status: 'ACTIVE' })
  })

  it('loads the first page and opens user detail', async () => {
    const wrapper = mount(UsersView, { global: { plugins: [ElementPlus] } })
    await flushPromises()

    expect(listUsers).toHaveBeenCalledWith(expect.objectContaining({ limit: 20, offset: 0 }))
    expect(wrapper.text()).toContain('测试用户')

    const detailButton = wrapper.find('tbody tr button')
    expect(detailButton.exists()).toBe(true)
    await detailButton.trigger('click')
    await flushPromises()

    expect(getUser).toHaveBeenCalledWith('58')
    wrapper.unmount()
  })
})
