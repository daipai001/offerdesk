import { defineConfig } from 'vite'
import vue from '@vitejs/plugin-vue'

/**
 * 管理端前端构建配置。
 *
 * 开发期直接跨域访问后端（后端 AdminWebConfig 已放开 localhost 端口的 CORS），
 * 所以这里不配 proxy —— 只留一套机制，避免「本地走代理、线上走跨域」两边行为不一致。
 */
export default defineConfig({
  plugins: [vue()],
  server: {
    port: 5173,
    strictPort: true
  },
  build: {
    rollupOptions: {
      output: {
        // 把稳定依赖拆出来，避免业务页面变动导致整包缓存失效。
        manualChunks: {
          vue: ['vue', 'vue-router'],
          element: ['element-plus', '@element-plus/icons-vue']
        }
      }
    }
  },
  test: {
    environment: 'jsdom',
    globals: true,
    include: ['src/**/*.test.js']
  }
})