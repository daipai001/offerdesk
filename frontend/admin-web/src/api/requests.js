import { request } from './client'

/**
 * 数据工单 API（openapi 的 admin-requests）。
 * 读用 request.read，重试/交付/批准清理用 request.process。
 */

function buildQuery({ status, cursor, limit } = {}) {
  const params = new URLSearchParams()
  if (status) params.set('status', status)
  if (cursor) params.set('cursor', cursor)
  if (limit) params.set('limit', limit)
  const query = params.toString()
  return query ? `?${query}` : ''
}

export function listExports(filters = {}) {
  return request(`/admin/requests/exports${buildQuery(filters)}`)
}

export function getExport(id) {
  return request(`/admin/requests/exports/${id}`)
}

export function retryExport(id) {
  return request(`/admin/requests/exports/${id}/retry`, { method: 'POST' })
}

export function deliverExport(id) {
  return request(`/admin/requests/exports/${id}/deliver`, { method: 'POST' })
}

export function listDeletions(filters = {}) {
  return request(`/admin/requests/deletions${buildQuery(filters)}`)
}

export function getDeletion(id) {
  return request(`/admin/requests/deletions/${id}`)
}

export function approveDeletion(id) {
  return request(`/admin/requests/deletions/${id}/approve`, { method: 'POST' })
}

export function cancelDeletion(id) {
  return request(`/admin/requests/deletions/${id}/cancel`, { method: 'POST' })
}