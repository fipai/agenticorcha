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
          50: '#FFF8F1',
          100: '#FFEFE1',
          300: '#FFC396',
          500: '#FF7A1A',
          700: '#B04A08',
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
