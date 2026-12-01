import { createRouter, createWebHistory } from 'vue-router'
import { getToken } from '../api/client'
import { authState, clearProfile, loadProfile } from '../stores/auth'
import AppLayout from '../layouts/AppLayout.vue'
import LoginView from '../views/LoginView.vue'
import OverviewView from '../views/OverviewView.vue'
import AssistantView from '../views/AssistantView.vue'
import UsersView from '../views/UsersView.vue'
import AuditView from '../views/AuditView.vue'
import RequestsView from '../views/RequestsView.vue'
import ParsesView from '../views/ParsesView.vue'
import MatchesView from '../views/MatchesView.vue'
import CareerView from '../views/CareerView.vue'
import SettingsView from '../views/SettingsView.vue'
import RulesView from '../views/RulesView.vue'

/**
 * 管理端路由。
 *
 * 守卫只做两件事：没令牌去登录页；有令牌但还没拿到身份就先拉一次 /admin/auth/me。
 * 令牌是否有效由后端判定 —— 守卫不做「猜测式」放行，避免前端和后端各维护一套判断。
 */
const routes = [
  {
    path: '/login',
    name: 'login',
    component: LoginView,
    meta: { public: true }
  },
  {
    path: '/',
    component: AppLayout,
    children: [
      { path: '', redirect: { name: 'overview' } },
      {
        path: 'overview',
        name: 'overview',
        component: OverviewView,
        meta: { title: '运营总览' }
      },
      {
        path: 'assistant',
        name: 'assistant',
        component: AssistantView,
        meta: { title: 'AI 助手' }
      },
      {
        path: 'users',
        name: 'users',
        component: UsersView,
        meta: { title: '用户管理' }
      },
      {
        path: 'audit',
        name: 'audit',
        component: AuditView,
        meta: { title: '审计日志' }
      },
      {
        path: 'requests',
        name: 'requests',
        component: RequestsView,
        meta: { title: '数据工单' }
      },
      {
        path: 'parses',
        name: 'parses',
        component: ParsesView,
        meta: { title: '解析任务' }
      },
      {
        path: 'matches',
        name: 'matches',
        component: MatchesView,
        meta: { title: '匹配质量' }
      },
      {
        path: 'career',
        name: 'career',
        component: CareerView,
        meta: { title: '岗位能力库' }
      },
      {
        path: 'settings',
        name: 'settings',
        component: SettingsView,
        meta: { title: '系统设置' }
      },
      {
        path: 'rules',
        name: 'rules',
        component: RulesView,
        meta: { title: '规则与词典' }
      }
    ]
  },
  { path: '/:pathMatch(.*)*', redirect: { name: 'overview' } }
]

const router = createRouter({
  history: createWebHistory(),
  routes
})

router.beforeEach(async (to) => {
  if (to.meta.public) {
    return true
  }
  if (!getToken()) {
    return { name: 'login', query: to.fullPath === '/' ? {} : { redirect: to.fullPath } }
  }
  if (!authState.profile) {
    try {
      await loadProfile()
    } catch (error) {
      // 令牌过期或被吊销：清掉本地身份，回登录页
      clearProfile()
      return { name: 'login', query: { redirect: to.fullPath } }
    }
  }
  return true
})

export default router