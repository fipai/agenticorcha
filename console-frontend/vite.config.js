import { defineConfig } from 'vite'
import react from '@vitejs/plugin-react'

// Console 前端 dev proxy 全部指向 Java 后端 (8088) — prod 部署时由 nginx 同源
// /admin/api/* 路由,这里只用于本地烟测.
// base: '/admin/' — 让 build 出来的 HTML/JS/CSS 引用都带 /admin/ 前缀,
// 否则 prod 部署到 orcha.fipai.cn/admin/ 时浏览器会请求 /assets/...
// (撞用户面 orcha SPA 的资源路径)
export default defineConfig({
  base: '/admin/',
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
