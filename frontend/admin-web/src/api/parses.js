import { request } from './client'

/**
 * 解析任务 API（openapi 的 admin-parses）。
 * 读用 parse.read；重试用 parse.retry；切换规则模式用 parse.rule。
 */

function buildQuery({ q, userId, status, engine, cursor, limit, offset } = {}) {
  const params = new URLSearchParams()
  if (q) params.set('q', q)
  if (userId !== undefined && userId !== null && userId !== '') params.set('user_id', userId)
  if (status) params.set('status', status)
  if (engine) params.set('engine', engine)
  if (cursor) params.set('cursor', cursor)
  if (limit) params.set('limit', limit)
  if (offset !== undefined && offset !== null) params.set('offset', offset)
  const query = params.toString()
  return query ? `?${query}` : ''
}

export function listParses(filters = {}) {
  return request(`/admin/parses${buildQuery(filters)}`)
}

export function getParse(id) {
  return request(`/admin/parses/${id}`)
}

export function retryParse(id) {
  return request(`/admin/parses/${id}/retry`, { method: 'POST' })
}

export function switchToRuleMode(id) {
  return request(`/admin/parses/${id}/rule-mode`, { method: 'POST' })
}