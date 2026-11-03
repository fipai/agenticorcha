import { defineConfig } from 'vite'
import react from '@vitejs/plugin-react'

export default defineConfig({
  plugins: [react()],
  server: {
    port: 3000,
    proxy: {
      // Phase 5.B 本地烟测:指向 orcha-mock.py :9998 — ECS 上指向 unified_main.py :9998
      '/api': {
        target: 'http://127.0.0.1:9998',
        changeOrigin: true,
      },
      // 控制面(Console :8088)。rewrite 去掉 /admin 前缀,与生产 nginx 的
      // `rewrite ^/admin(/.*)$ $1 break` 保持一致。
      '/admin/api': {
        target: 'http://127.0.0.1:8088',
        changeOrigin: true,
        rewrite: (path) => path.replace(/^\/admin/, ''),
      },
    },
  },
})
