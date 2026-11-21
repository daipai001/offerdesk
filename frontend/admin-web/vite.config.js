import { defineConfig } from 'vite'
import vue from '@vitejs/plugin-vue'
import Components from 'unplugin-vue-components/vite'
import { ElementPlusResolver } from 'unplugin-vue-components/resolvers'

/**
 * 管理端前端工程配置。
 *
 * 测试环境使用 @vue/test-utils 手动安装 ElementPlus，不启用自动导入插件，
 * 避免 Vitest 处理自动注入的 CSS；生产构建启用按需组件导入以减小包体。
 */
export default defineConfig(({ mode }) => ({
  plugins: [
    vue(),
    ...(mode === 'test' ? [] : [
      Components({
        resolvers: [ElementPlusResolver({ importStyle: 'css' })]
      })
    ])
  ],
  server: {
    port: 5173,
    strictPort: true
  },
  build: {
    rollupOptions: {
      output: {
        // 只拆稳定框架；Element Plus 交给按需组件插件自然分块。
        manualChunks: {
          vue: ['vue', 'vue-router']
        }
      }
    }
  },
  test: {
    environment: 'jsdom',
    globals: true,
    include: ['src/**/*.test.js']
  }
}))
