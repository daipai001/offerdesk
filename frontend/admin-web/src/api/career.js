import { request } from './client'

/**
 * 岗位能力库 API（openapi tag: admin-career）。
 * 读用 career.read；重建统计用 career.manage。
 */
export function getCareerDirections() {
  return request('/admin/career/directions')
}

export function getCareerCapabilities() {
  return request('/admin/career/capabilities')
}

export function mergeCareerAlias(alias, targetCapabilityCode) {
  return request('/admin/career/capability-aliases/merge', {
    method: 'POST',
    body: { alias, target_capability_code: targetCapabilityCode }
  })
}

export function listJobClusters({ q, family, direction, minSamples, unclassified, limit = 50, offset = 0 } = {}) {
  const params = new URLSearchParams()
  if (q) params.set('q', q)
  if (family) params.set('family', family)
  if (direction) params.set('direction', direction)
  if (minSamples) params.set('min_samples', String(minSamples))
  if (unclassified) params.set('unclassified', 'true')
  params.set('limit', String(limit))
  params.set('offset', String(offset))
  return request(`/admin/career/job-clusters?${params.toString()}`)
}

export function getJobCluster(id) {
  return request(`/admin/career/job-clusters/${encodeURIComponent(id)}`)
}

export function updateJobCluster(id, payload) {
  return request(`/admin/career/job-clusters/${encodeURIComponent(id)}`, {
    method: 'PATCH',
    body: payload
  })
}

export function updateCareerSample(id, status) {
  return request(`/admin/career/samples/${encodeURIComponent(id)}`, {
    method: 'PATCH',
    body: { status }
  })
}

export function mergeJobCluster(sourceId, targetId) {
  return request(`/admin/career/job-clusters/${encodeURIComponent(sourceId)}`
    + `/merge-into/${encodeURIComponent(targetId)}`, { method: 'POST' })
}

export function splitJobCluster(sourceId, sampleIds, newTitle) {
  return request(`/admin/career/job-clusters/${encodeURIComponent(sourceId)}/split`, {
    method: 'POST',
    body: { sample_ids: sampleIds, new_title: newTitle }
  })
}

export function rebuildCareerMarket() {
  return request('/admin/career/rebuild', { method: 'POST' })
}

export function startCareerRebuild() {
  return request('/admin/career/rebuild-async', { method: 'POST' })
}

export function getCareerTask(id) {
  return request(`/admin/career/tasks/${encodeURIComponent(id)}`)
}

export function rebuildJobExtractions() {
  return request('/admin/career/extractions/rebuild', { method: 'POST' })
}

export function startCareerExtractionRebuild() {
  return request('/admin/career/extractions/rebuild-async', { method: 'POST' })
}

export function getCareerMetrics(days = 30) {
  return request(`/admin/career/metrics?days=${encodeURIComponent(days)}`)
}
