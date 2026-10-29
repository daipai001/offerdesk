import { request } from './client'

/**
 * 运营总览 API（openapi 的 admin-overview）。
 * 不传 from/to 时后端默认最近 7 天；区间最长 90 天。
 */
export function getOverview({ from, to } = {}) {
  const params = new URLSearchParams()
  if (from) params.set('from', from)
  if (to) params.set('to', to)
  const query = params.toString()
  return request(`/admin/overview${query ? `?${query}` : ''}`)
}