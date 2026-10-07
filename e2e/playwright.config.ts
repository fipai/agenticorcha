import { defineConfig, devices } from '@playwright/test'

/**
 * AgenticOrcha E2E config — drives the 11 cases in docs/C-E2E.md.
 *
 * baseURL 三档:
 *   - userApi :9998    Python Starlette Unified Gateway
 *   - adminApi :8088   Java Spring Boot Console backend
 *   - userSpa :5173    用户面前端 dev (Vite default)
 *   - adminSpa :5174   控制面前端 dev (pnpm dev --port 5174)
 *
 * 生产 / 预发通过环境变量切:
 *   USER_SPA=https://orcha.fipai.cn pnpm test
 */

const userApi = process.env.USER_API ?? 'http://localhost:9998'
const adminApi = process.env.ADMIN_API ?? 'http://localhost:8088'
const userSpa = process.env.USER_SPA ?? 'http://localhost:5173'
const adminSpa = process.env.ADMIN_SPA ?? 'http://localhost:5174'

export default defineConfig({
  testDir: './specs',
  fullyParallel: true,
  forbidOnly: !!process.env.CI,
  retries: process.env.CI ? 2 : 0,
  workers: process.env.CI ? 1 : undefined,
  reporter: process.env.CI ? [['html', { open: 'never' }], ['github']] : 'list',
  timeout: 30_000,
  expect: { timeout: 5_000 },

  use: {
    baseURL: userApi,         // 默认 baseURL = userApi, spec 内可用 page.goto(`${adminApi}/...`) 切
    trace: 'retain-on-failure',
    screenshot: 'only-on-failure',
    video: 'retain-on-failure',
  },

  projects: [
    {
      name: 'chromium',
      use: { ...devices['Desktop Chrome'] },
    },
  ],

  // 把 baseURLs 暴露给 spec,避免硬编码
  // 使用方式:  import { URLs } from '../fixtures/helpers'
  //          await request.get(`${URLs.adminApi}/api/v1/me`)
})