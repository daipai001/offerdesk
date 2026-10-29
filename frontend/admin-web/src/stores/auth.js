import { reactive } from 'vue'
import { request } from '../api/client'

/**
 * 管理端登录态。
 *
 * 只用 Vue 的 reactive 做一个最小 store，不引 Pinia：当前只有「当前管理员」一份状态，
 * 引状态库属于为未来的复杂度提前买单。后续模块多了再迁。
 */
export const authState = reactive({
  profile: null
})

/** 读取当前管理员；已加载过就直接复用，刷新页面时由路由守卫调用一次。 */
export async function loadProfile(force = false) {
  if (authState.profile && !force) {
    return authState.profile
  }
  authState.profile = await request('/admin/auth/me')
  return authState.profile
}

export function setProfile(profile) {
  authState.profile = profile
}

export function clearProfile() {
  authState.profile = null
}

/**
 * 权限判断，用于控制按钮/菜单可见性。
 * 真正的拦截在后端 —— 前端隐藏只是体验，不是安全边界。
 */
export function can(permission) {
  return (authState.profile?.permissions || []).includes(permission)
}