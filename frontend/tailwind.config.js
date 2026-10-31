/** @type {import('tailwindcss').Config} */
export default {
  content: [
    "./index.html",
    "./src/**/*.{js,ts,jsx,tsx}",
  ],
  theme: {
    extend: {
      colors: {
        // 主品牌色：与 DecisionOps / DataCognis 同族（琥珀 #FF7A1A / #EA580C）
        brand: {
          50: '#FFF8F1',
          100: '#FFEFE1',
          300: '#FFC396',
          500: '#FF7A1A',
          700: '#B04A08',
        },
        // 文字主色（与 mark 渐变起点同色，保证品牌一致性）
        ink: {
          900: '#0B1220',
          700: '#1F2937',
          500: '#475569',
        },
        // 兼容老代码：用 primary 别名到 brand.500
        primary: {
          DEFAULT: '#FF7A1A',
          hover: '#E5620A',
          light: '#FFF8F1',
          border: '#FFDCC0',
        },
        sidebar: {
          width: '240px',
          collapsed: '64px',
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
