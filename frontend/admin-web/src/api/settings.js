import { request } from './client'

/**
 * 系统设置 API（openapi 的 admin-settings）+ 管理员账号写接口。
 * 读用 settings.read；保存与危险操作用 settings.update；管理员读写用 admin.read / admin.manage。
 */

export function getSettings() {
  return request('/admin/settings')
}

export function patchSettings(patch) {
  return request('/admin/settings', { method: 'PATCH', body: patch })
}

export function runSettingsAction(action, confirmText) {
  return request('/admin/settings/actions', {
    method: 'POST',
    body: { action, confirm_text: confirmText }
  })
}

export function listAdmins() {
  return request('/admin/admins')
}

export function listRoles() {
  return request('/admin/roles')
}

export function createAdmin(payload) {
  return request('/admin/admins', { method: 'POST', body: payload })
}

export function updateAdmin(id, patch) {
  return request(`/admin/admins/${id}`, { method: 'PATCH', body: patch })
}

export function resetAdminPassword(id, password) {
  return request(`/admin/admins/${id}/password`, { method: 'POST', body: { password } })
}

export function deleteAdmin(id) {
  return request(`/admin/admins/${id}`, { method: 'DELETE' })
}
