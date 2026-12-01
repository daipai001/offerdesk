import { flushPromises, mount } from '@vue/test-utils'
import { beforeEach, describe, expect, it, vi } from 'vitest'

vi.mock('../stores/auth', () => ({
  can: vi.fn(() => true)
}))

vi.mock('../api/assistant', () => ({
  getAssistantStatus: vi.fn(),
  chatAssistant: vi.fn()
}))

import AssistantView from './AssistantView.vue'
import { chatAssistant, getAssistantStatus } from '../api/assistant'
import { can } from '../stores/auth'

describe('AssistantView', () => {
  beforeEach(() => {
    vi.clearAllMocks()
    can.mockReturnValue(true)
    getAssistantStatus.mockResolvedValue({
      enabled: true,
      available: true,
      api_key_configured: true,
      model: 'deepseek-chat',
      budget_cny: 200,
      spent_today_cny: 3.5,
      remaining_cny: 196.5,
      rate_limit_per_minute: 10,
      max_question_chars: 2000
    })
    chatAssistant.mockResolvedValue({
      answer: '结论：先检查失败类型。\n依据：成功率为 75%。\n建议：按错误类型分组排查。',
      context_type: 'OVERVIEW',
      context_id: null,
      model: 'deepseek-chat',
      tokens_in: 120,
      tokens_out: 60,
      cost_cny: 0.0012,
      latency_ms: 350
    })
  })

  it('loads status and sends a single-turn overview question', async () => {
    const wrapper = mount(AssistantView)
    await flushPromises()

    expect(getAssistantStatus).toHaveBeenCalled()
    expect(wrapper.text()).toContain('deepseek-chat')
    expect(wrapper.text()).toContain('¥3.50 / ¥200.00')

    await wrapper.find('.question-input').setValue('最近 7 天解析成功率偏低，先查什么？')
    await wrapper.find('.composer').trigger('submit')
    await flushPromises()

    expect(chatAssistant).toHaveBeenCalledWith({
      question: '最近 7 天解析成功率偏低，先查什么？',
      context_type: 'OVERVIEW',
      context_id: null
    })
    expect(wrapper.text()).toContain('先检查失败类型')
    expect(wrapper.text()).toContain('180 tokens')
    wrapper.unmount()
  })

  it('requires an id for parse and match contexts', async () => {
    const wrapper = mount(AssistantView)
    await flushPromises()

    await wrapper.findAll('.context-option')[2].trigger('click')
    await wrapper.find('.question-input').setValue('解释这个分数')
    await wrapper.find('.composer').trigger('submit')
    await flushPromises()

    expect(chatAssistant).not.toHaveBeenCalled()
    expect(wrapper.text()).toContain('请输入有效的匹配解释 ID')

    await wrapper.find('.context-id').setValue('9')
    await wrapper.find('.composer').trigger('submit')
    await flushPromises()

    expect(chatAssistant).toHaveBeenCalledWith({
      question: '解释这个分数',
      context_type: 'MATCH',
      context_id: 9
    })
    wrapper.unmount()
  })

  it('disables sending without assistant.use', async () => {
    can.mockReturnValue(false)
    const wrapper = mount(AssistantView)
    await flushPromises()

    expect(wrapper.text()).toContain('assistant.use')
    expect(wrapper.find('.send-btn').attributes('disabled')).toBeDefined()
    wrapper.unmount()
  })
})
