import { flushPromises, mount } from '@vue/test-utils'
import ElementPlus from 'element-plus'
import { beforeEach, describe, expect, it, vi } from 'vitest'

vi.mock('vue-router', () => ({
  useRouter: () => ({ replace: vi.fn() })
}))

vi.mock('../utils/feedback', () => ({
  confirmAction: vi.fn().mockResolvedValue(true),
  promptAction: vi.fn().mockResolvedValue('确认执行'),
  notifySuccess: vi.fn(),
  notifyInfo: vi.fn(),
  notifyWarning: vi.fn()
}))

vi.mock('../api/settings', () => ({
  getSettings: vi.fn().mockResolvedValue({
    flags: {
      externalParse: true,
      wechatPush: true,
      autoRetry: true,
      purgeJob: true,
      manualReview: true
    },
    model: { enabled: true, modelName: '', baseUrl: '', dailyBudgetCny: 200, timeoutSeconds: 20, fallback: 'RULE' },
    runtime: {
      aiEnabled: false,
      aiAvailable: false,
      model: 'deepseek-chat',
      baseUrl: 'https://api.deepseek.com/v1',
      apiKeyConfigured: false,
      apiKeySource: 'NONE'
    },
    retention: { auditDays: 730, analyzerDays: 30, backupDays: 30 }
  }),
  patchSettings: vi.fn().mockResolvedValue({
    flags: {},
    model: {},
    retention: {}
  }),
  runSettingsAction: vi.fn(),
  getBackups: vi.fn().mockResolvedValue({ retention_days: 30, files: [] }),
  runBackupNow: vi.fn(),
  setupMfa: vi.fn(),
  enableMfa: vi.fn(),
  disableMfa: vi.fn(),
  listAdmins: vi.fn().mockResolvedValue({ items: [] }),
  listRoles: vi.fn().mockResolvedValue({ items: [] }),
  createAdmin: vi.fn(),
  updateAdmin: vi.fn(),
  resetAdminPassword: vi.fn(),
  deleteAdmin: vi.fn()
}))

import SettingsView from './SettingsView.vue'
import { getSettings } from '../api/settings'
import { setProfile } from '../stores/auth'

describe('SettingsView', () => {
  beforeEach(() => {
    vi.clearAllMocks()
  })

  it('keeps save disabled for a read-only settings viewer', async () => {
    setProfile({ id: '1', permissions: ['settings.read', 'admin.read'], mfa_enabled: false })
    const wrapper = mount(SettingsView, { global: { plugins: [ElementPlus] } })
    await flushPromises()

    const save = wrapper.find('.save-row button')
    expect(save.exists()).toBe(true)
    expect(save.attributes('disabled')).toBeDefined()
    wrapper.unmount()
  })

  it('enables save for settings.update when MFA is enabled and shows admin section', async () => {
    setProfile({ id: '1', permissions: ['settings.read', 'settings.update', 'admin.read'], mfa_enabled: true })
    const wrapper = mount(SettingsView, { global: { plugins: [ElementPlus] } })
    await flushPromises()

    const save = wrapper.find('.save-row button')
    expect(save.attributes('disabled')).toBeUndefined()
    expect(wrapper.text()).toContain('管理员')
    wrapper.unmount()
  })

  it('keeps high-risk save disabled until MFA is bound', async () => {
    setProfile({ id: '1', permissions: ['settings.read', 'settings.update'], mfa_enabled: false })
    const wrapper = mount(SettingsView, { global: { plugins: [ElementPlus] } })
    await flushPromises()

    expect(wrapper.find('.save-row button').attributes('disabled')).toBeDefined()
    expect(wrapper.text()).toContain('绑定 MFA')
    wrapper.unmount()
  })

  it('shows the account security card and MFA status', async () => {
    setProfile({ id: '1', permissions: ['settings.read'], mfa_enabled: false })
    const wrapper = mount(SettingsView, { global: { plugins: [ElementPlus] } })
    await flushPromises()

    expect(wrapper.text()).toContain('我的账号安全')
    expect(wrapper.text()).toContain('MFA 未开启')
    expect(wrapper.text()).toContain('开启 MFA')
    wrapper.unmount()
  })

  it('masks a configured api key and offers an edit action', async () => {
    getSettings.mockResolvedValueOnce({
      flags: {},
      model: { enabled: true, modelName: '', baseUrl: '', dailyBudgetCny: 200, timeoutSeconds: 120, fallback: 'RULE' },
      runtime: {
        aiEnabled: true,
        aiAvailable: true,
        model: 'deepseek-chat',
        baseUrl: 'https://api.deepseek.com/v1',
        apiKeyConfigured: true,
        apiKeySource: 'ENVIRONMENT'
      },
      retention: { auditDays: 730, analyzerDays: 30, backupDays: 30 }
    })
    setProfile({ id: '1', permissions: ['settings.read', 'settings.update'], mfa_enabled: false })
    const wrapper = mount(SettingsView, { global: { plugins: [ElementPlus] } })
    await flushPromises()

    const keyField = wrapper.findAll('.field').find((field) => field.find('span').text() === '接口密钥')
    expect(keyField.find('input').element.value).toBe('************')
    expect(keyField.find('button').text()).toContain('修改')
    wrapper.unmount()
  })
})
