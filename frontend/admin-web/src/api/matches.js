import { request } from './client'

/**
 * 匹配质量 API（openapi 的 admin-matches）。
 * 读用 match.read；复核/标记用 match.review。
 */

function buildQuery({ q, userId, reviewStatus, minScore, cursor, limit, offset } = {}) {
  const params = new URLSearchParams()
  if (q) params.set('q', q)
  if (userId !== undefined && userId !== null && userId !== '') params.set('user_id', userId)
  if (reviewStatus) params.set('review_status', reviewStatus)
  if (minScore !== undefined && minScore !== null && minScore !== '') params.set('min_score', minScore)
  if (cursor) params.set('cursor', cursor)
  if (limit) params.set('limit', limit)
  if (offset !== undefined && offset !== null) params.set('offset', offset)
  const query = params.toString()
  return query ? `?${query}` : ''
}

export function listMatches(filters = {}) {
  return request(`/admin/matches${buildQuery(filters)}`)
}

export function getMatch(id) {
  return request(`/admin/matches/${id}`)
}

export function reviewMatch(id, reviewStatus, note) {
  return request(`/admin/matches/${id}/review`, {
    method: 'PATCH',
    body: { review_status: reviewStatus, note }
  })
}