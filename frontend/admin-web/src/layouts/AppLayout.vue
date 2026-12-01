<script setup>
import { computed } from 'vue'
import { useRouter } from 'vue-router'
import { clearToken, request } from '../api/client'
import { authState, can, clearProfile } from '../stores/auth'

/**
 * 管理端外壳：左侧模块导航 + 顶部当前管理员。
 *
 * 导航项与《后台操作手册》的 8 个模块一一对应；已落地的可点击进入，
 * 其余标记为待实现而不是隐藏 —— 让看的人一眼知道还差多少。
 */
const MODULES = [
  { name: 'overview', label: '总览', ready: true },
  { name: 'assistant', label: 'AI 助手', ready: true, permission: 'assistant.use' },
  { name: 'users', label: '用户管理', ready: true },
  { name: 'parses', label: '解析任务', ready: true },
  { name: 'matches', label: '匹配质量', ready: true },
  { name: 'career', label: '岗位能力库', ready: true },
  { name: 'rules', label: '规则与词典', ready: true },
  { name: 'audit', label: '审计日志', ready: true },
  { name: 'requests', label: '数据工单', ready: true },
  { name: 'settings', label: '系统设置', ready: true }
]

const router = useRouter()

const title = computed(() => router.currentRoute.value.meta.title || '运营管理后台')
const profile = computed(() => authState.profile)
const modules = computed(() =>
  MODULES.filter((item) => !item.permission || can(item.permission))
)

async function logout() {
  // 先让服务端吊销会话（失败不阻断退出），再清本地令牌；吊销后旧 access 令牌立即失效
  try {
    await request('/admin/auth/logout', { method: 'POST' })
  } catch (error) {
    // 令牌已失效或网络异常时忽略，本地清理照常执行
  }
  clearToken()
  clearProfile()
  router.replace({ name: 'login' })
}
</script>

<template>
  <div class="shell">
    <aside class="side">
      <div class="brand">
        <span class="brand-mark">OD</span>
        <div class="brand-text">
          <strong>OfferDesk</strong>
          <small>运营管理后台</small>
        </div>
      </div>
      <nav class="nav">
        <template v-for="item in modules" :key="item.label">
          <router-link v-if="item.ready" class="nav-item" :to="{ name: item.name }">
            {{ item.label }}
          </router-link>
          <span v-else class="nav-item nav-item--todo">
            {{ item.label }}
            <em>待实现</em>
          </span>
        </template>
      </nav>
    </aside>

    <div class="main">
      <header class="topbar">
        <h1>{{ title }}</h1>
        <div class="account" v-if="profile">
          <div class="account-text">
            <strong>{{ profile.display_name }}</strong>
            <small>{{ profile.email }} · {{ (profile.roles || []).join(' / ') }}</small>
          </div>
          <button class="btn" type="button" @click="logout">退出登录</button>
        </div>
      </header>
      <section class="content">
        <router-view v-slot="{ Component, route }">
          <transition name="page" mode="out-in">
            <component :is="Component" :key="route.path" />
          </transition>
        </router-view>
      </section>
    </div>
  </div>
</template>

<style scoped>
.shell {
  display: grid;
  grid-template-columns: 220px minmax(0, 1fr);
  grid-template-rows: minmax(0, 1fr);
  height: 100%;
  overflow: hidden;
}

.side {
  display: flex;
  flex-direction: column;
  gap: 24px;
  min-height: 0;
  padding: 20px 16px;
  background: var(--sidebar);
  color: #fff;
  overflow-y: auto;
}

.brand {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 0 6px;
}

.brand-mark {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 32px;
  height: 32px;
  border-radius: var(--radius);
  background: var(--brand);
  color: #fff;
  font-weight: 600;
}

.brand-text {
  display: grid;
  line-height: 18px;
}

.brand-text small {
  color: var(--sidebar-muted);
  font-size: 12px;
}

.nav {
  display: grid;
  gap: 4px;
  align-content: start;
}

.nav-item {
  display: flex;
  align-items: center;
  justify-content: space-between;
  height: 38px;
  padding: 0 12px;
  border-radius: var(--radius);
  color: var(--sidebar-muted);
}

.nav-item:hover {
  background: rgba(255, 255, 255, 0.06);
  color: #fff;
}

.nav-item.router-link-active {
  background: rgba(15, 157, 88, 0.16);
  color: #fff;
}

.nav-item--todo {
  opacity: 0.55;
  cursor: not-allowed;
}

.nav-item--todo em {
  font-size: 11px;
  font-style: normal;
  color: var(--sidebar-muted);
}

.main {
  display: flex;
  flex-direction: column;
  min-width: 0;
  min-height: 0;
  overflow: hidden;
}

.topbar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  flex: 0 0 64px;
  gap: 16px;
  height: 64px;
  padding: 0 24px;
  background: var(--surface);
  border-bottom: 1px solid var(--border);
}

.topbar h1 {
  margin: 0;
  font-size: 16px;
  font-weight: 600;
}

.account {
  display: flex;
  align-items: center;
  gap: 12px;
}

.account-text {
  display: grid;
  line-height: 18px;
  text-align: right;
}

.account-text small {
  color: var(--text-muted);
  font-size: 12px;
}

.content {
  flex: 1;
  min-height: 0;
  padding: 24px;
  overflow: auto;
  overscroll-behavior: contain;
  /* 切换动画期间页面会右移 38px，裁掉横向溢出以免闪出横向滚动条 */
  overflow-x: hidden;
}

/* 页面切换：旧页左移淡出，新页从右侧滑入。
   用 out-in 而不是并排过渡，避免两张页面在一瞬间同时占位把容器撑高。 */
.page-enter-active {
  transition: opacity 0.22s ease, transform 0.26s cubic-bezier(0.22, 0.61, 0.36, 1);
}

.page-leave-active {
  transition: opacity 0.14s ease, transform 0.16s ease;
}

.page-enter-from {
  opacity: 0;
  transform: translateX(38px);
}

.page-leave-to {
  opacity: 0;
  transform: translateX(-26px);
}

@media (prefers-reduced-motion: reduce) {
  .page-enter-active,
  .page-leave-active {
    transition: none;
  }
}
</style>