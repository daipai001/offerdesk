import { createApp } from 'vue'
import ElementPlus from 'element-plus'
import zhCn from 'element-plus/es/locale/lang/zh-cn'
import 'element-plus/dist/index.css'
import App from './App.vue'
import router from './router'
import { onUnauthorized } from './api/client'
import './styles/base.css'

// 令牌失效时统一退回登录页：放在这里注册，避免 api/client 反向依赖 router 造成循环引用。
onUnauthorized(() => {
  const redirect = router.currentRoute.value.fullPath
  router.replace({ name: 'login', query: redirect.startsWith('/login') ? {} : { redirect } })
})

createApp(App).use(ElementPlus, { locale: zhCn }).use(router).mount('#app')
