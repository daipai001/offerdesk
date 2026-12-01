import { request } from './client'

/**
 * 管理端 AI 助手 API。
 *
 * <p>单轮问答：每次只带一个问题 + 一个上下文。上下文由后端按权限读取并脱敏，
 * 前端不拼简历、JD 或用户资料。</p>
 */
export function getAssistantStatus() {
  return request('/admin/assistant/status')
}

export function chatAssistant({ question, contextType, contextId }) {
  return request('/admin/assistant/chat', {
    method: 'POST',
    body: {
      question,
      context_type: contextType,
      context_id: contextId ?? null
    }
  })
}
