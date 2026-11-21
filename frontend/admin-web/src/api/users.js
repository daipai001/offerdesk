import { request } from './client'

/**
 * 用户目录 API：与 openapi-admin-v1.9.yaml 的 admin-users 契约一一对应。
 * 返回体已由 client.js 统一解包，这里直接拿到 data。
 */

/** 用户列表（脱敏）：q/status/consent 筛选 + created_at 倒序游标分页。 */
export function listUsers({ q, openid, status, consent, cursor, limit, offset } = {}) {
  const params = new URLSearchParams()
  if (q) params.set('q', q)
  if (openid) params.set('openid', openid)
  if (status) params.set('status', status)
  if (consent) params.set('consent', consent)
  if (cursor) params.set('cursor', cursor)
  if (limit) params.set('limit', limit)
  if (offset !== undefined && offset !== null) params.set('offset', offset)
  const query = params.toString()
  return request(`/admin/users${query ? `?${query}` : ''}`)
}

/** 用户详情（脱敏）：含最近审计与数据工单。 */
export function getUser(id) {
  return request(`/admin/users/${id}`)
}

/** 禁用/启用：status 只允许 ACTIVE / DISABLED。 */
export function updateUserStatus(id, status, reason) {
  return request(`/admin/users/${id}/status`, { method: 'PATCH', body: { status, reason } })
}

/** 创建导出工单（202）。 */
export function createExport(id, format = 'JSON') {
  return request(`/admin/users/${id}/exports`, { method: 'POST', body: { format } })
}

/** 创建删除工单（201，7 天冷静期）。 */
export function createDeletion(id, reason) {
  return request(`/admin/users/${id}/deletions`, { method: 'POST', body: { reason } })
}