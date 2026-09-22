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
    },
  },
})
