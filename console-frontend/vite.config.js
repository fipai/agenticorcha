import { defineConfig } from 'vite'
import react from '@vitejs/plugin-react'

// Console 前端 dev proxy 全部指向 Java 后端 (8088) — prod 部署时由 nginx 同源
// /admin/api/* 路由,这里只用于本地烟测.
export default defineConfig({
  plugins: [react()],
  server: {
    port: 3001,
    proxy: {
      '/api': {
        target: 'http://127.0.0.1:8088',
        changeOrigin: true,
      },
    },
  },
  build: {
    outDir: 'dist',
    sourcemap: true,
  },
})
