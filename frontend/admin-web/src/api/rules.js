import { request } from './client'

/**
 * 规则与词典 API（openapi 的 admin-rules）。
 * 读用 rule.read；建草稿 rule.write；发布 rule.publish；回滚 rule.rollback。
 */

export function listRuleVersions(type) {
  return request(`/admin/rules?type=${encodeURIComponent(type)}`)
}

export function getRuleVersion(id) {
  return request(`/admin/rules/versions/${id}`)
}

export function getRuleDiff(id) {
  return request(`/admin/rules/versions/${id}/diff`)
}

export function createRuleDraft(payload) {
  return request('/admin/rules/versions', { method: 'POST', body: payload })
}

/** 编辑草稿：整份快照覆盖替换（只允许 DRAFT）。 */
export function updateRuleDraft(id, payload) {
  return request(`/admin/rules/versions/${id}`, { method: 'PATCH', body: payload })
}

export function publishRuleVersion(id) {
  return request(`/admin/rules/versions/${id}/publish`, { method: 'POST' })
}

export function rollbackRuleVersion(id) {
  return request(`/admin/rules/versions/${id}/rollback`, { method: 'POST' })
}