import { request, requestFile } from './client'

/**
 * 审计日志 API：只读列表、详情与 CSV 下载（openapi 的 admin-audit）。
 * 导出需要 audit.export 权限，且后端会把这次导出本身写进审计。
 */

function buildQuery({ q, action, result, from, to, cursor, limit, offset } = {}) {
  const params = new URLSearchParams()
  if (q) params.set('q', q)
  if (action) params.set('action', action)
  if (result) params.set('result', result)
  if (from) params.set('from', from)
  if (to) params.set('to', to)
  if (cursor) params.set('cursor', cursor)
  if (limit) params.set('limit', limit)
  if (offset !== undefined && offset !== null) params.set('offset', offset)
  const query = params.toString()
  return query ? `?${query}` : ''
}

/** 审计列表：q/action/result/日期筛选 + created_at 倒序游标分页。 */
export function listAudit(filters = {}) {
  return request(`/admin/audit${buildQuery(filters)}`)
}

/** 审计详情：返回 meta 原文解析后的对象。 */
export function getAudit(id) {
  return request(`/admin/audit/${id}`)
}

/** 导出 CSV（文件流），返回 { blob, fileName }。 */
export function exportAuditCsv(filters = {}) {
  return requestFile(`/admin/audit/export${buildQuery(filters)}`)
}