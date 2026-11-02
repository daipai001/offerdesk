import { request } from './client'

/**
 * 岗位能力库 API（openapi tag: admin-career）。
 * 读用 career.read；重建统计用 career.manage。
 */
export function getCareerDirections() {
  return request('/admin/career/directions')
}

export function listJobClusters({ q, family, direction, minSamples, limit = 100 } = {}) {
  const params = new URLSearchParams()
  if (q) params.set('q', q)
  if (family) params.set('family', family)
  if (direction) params.set('direction', direction)
  if (minSamples) params.set('min_samples', String(minSamples))
  params.set('limit', String(limit))
  return request(`/admin/career/job-clusters?${params.toString()}`)
}

export function getJobCluster(id) {
  return request(`/admin/career/job-clusters/${encodeURIComponent(id)}`)
}

export function rebuildCareerMarket() {
  return request('/admin/career/rebuild', { method: 'POST' })
}
