/** @type {import('tailwindcss').Config} */
// 与主前端 frontend/tailwind.config.js 同源 — 合并后保持单一品牌色.
// Console 主题偏冷色 (slate) 区别于主前端的暖色,这里保留 brand 色但默认 ink/slate.
export default {
  content: [
    './index.html',
    './src/**/*.{js,ts,jsx,tsx}',
  ],
  theme: {
    extend: {
      colors: {
        brand: {
          50: '#FFF7ED',
          100: '#FFEDD5',
          300: '#FDBA74',
          500: '#F97316',
          700: '#C2410C',
        },
        ink: {
          900: '#0B1220',
          700: '#1F2937',
          500: '#475569',
        },
      },
      boxShadow: {
        'md': '0 4px 12px rgba(0, 0, 0, 0.06)',
        'lg': '0 10px 30px rgba(0, 0, 0, 0.10)',
      },
      borderRadius: {
        'xl': '12px',
      },
    },
  },
  plugins: [],
}
