import { flushPromises, mount } from '@vue/test-utils'
import ElementPlus from 'element-plus'
import { beforeEach, describe, expect, it, vi } from 'vitest'

vi.mock('vue-router', () => ({
  useRoute: () => ({ query: {} }),
  useRouter: () => ({ replace: vi.fn() })
}))

vi.mock('../api/client', () => {
  class ApiError extends Error {}
  return {
    ApiError,
    request: vi.fn(),
    setTokens: vi.fn()
  }
})

vi.mock('../stores/auth', () => ({
  setProfile: vi.fn()
}))

import LoginView from './LoginView.vue'
import { request, setTokens } from '../api/client'

describe('LoginView', () => {
  beforeEach(() => {
    vi.clearAllMocks()
    window.matchMedia = vi.fn().mockReturnValue({
      matches: true,
      addEventListener: vi.fn(),
      removeEventListener: vi.fn()
    })
    HTMLCanvasElement.prototype.getContext = vi.fn(() => null)
    request.mockImplementation((path) => {
      if (path === '/admin/auth/captcha') {
        return Promise.resolve({ captcha_id: 'captcha-1', image: 'data:image/png;base64,AA==' })
      }
      if (path === '/admin/auth/login') {
        return Promise.resolve({ mfa_required: true, mfa_ticket: 'ticket-1' })
      }
      return Promise.resolve({})
    })
  })

  it('submits credentials and moves to the MFA step', async () => {
    const wrapper = mount(LoginView, { global: { plugins: [ElementPlus] } })
    await flushPromises()

    await wrapper.find('#login-email').setValue('ops@example.com')
    await wrapper.find('#login-password').setValue('secret')
    await wrapper.find('#login-captcha').setValue('AB12')
    await wrapper.find('form').trigger('submit')
    await flushPromises()

    expect(request).toHaveBeenCalledWith('/admin/auth/login', expect.objectContaining({
      method: 'POST',
      body: expect.objectContaining({
        email: 'ops@example.com',
        password: 'secret',
        captcha_id: 'captcha-1',
        captcha_code: 'AB12'
      })
    }))
    expect(wrapper.text()).toContain('二次验证')
    expect(setTokens).not.toHaveBeenCalled()
    wrapper.unmount()
  })
})
