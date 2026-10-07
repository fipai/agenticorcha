import { test, expect, request } from '@playwright/test'
import { URLs, authHeaders } from '../fixtures/helpers'

/**
 * C-E2E-6: 用户面 chat 流式 + token 用量上报
 * @see docs/C-E2E.md §C-E2E-6
 */

const isAgentGatewayUp = async (): Promise<boolean> => {
  try {
    const ctx = await request.newContext()
    const r = await ctx.get('http://localhost:8081/healthz', { timeout: 2_000 })
    await ctx.dispose()
    return r.ok()
  } catch {
    return false
  }
}

test.describe('C-E2E-6: chat stream + token_usage', () => {
  test('POST /api/v1/chat returns SSE stream', async () => {
    test.skip(!(await isAgentGatewayUp()), 'agent gateway :8081 not running — chat needs upstream')
    const ctx = await request.newContext({ baseURL: URLs.userApi, extraHTTPHeaders: authHeaders() })
    const r = await ctx.post('/api/v1/chat', {
      data: { session_id: `e2e-conv-${Date.now()}`, message: 'hi', model_name: 'default', user_id: 1 },
      timeout: 15_000,
    })
    expect(r.status()).toBe(200)
    const buf = await r.body()
    const text = buf.toString('utf-8')
    expect(text).toMatch(/\[start\]/)
    expect(text).toMatch(/\[assistant\]/)
    await ctx.dispose()
  })

  test('UI: chat page renders + input + send button', async ({ page }) => {
    // 注: 用户面 SPA RequireAuth 在 dev 无 cookie 时跳 home.fipai.cn/login,
    // 这是设计行为(无登录用户口确实无意义),不是测试对象。
    // 用户面 UI 烟测依赖 prod 部署的 cookie SSO,本地 dev 跳过。
    test.skip(!process.env.CI, 'User SPA UI requires cookie SSO — dev redirect to home.fipai.cn')
    await page.goto(URLs.userSpa + '/', { waitUntil: 'domcontentloaded' })
    const textarea = page.locator('textarea[placeholder*="输入你的问题"]')
    await expect(textarea).toBeVisible({ timeout: 15_000 })

    await textarea.fill('你好 e2e')
    const sendBtn = page.locator('button:has-text("发送"), button:has(i.fa-paper-plane)')
    await expect(sendBtn.first()).toBeVisible()
  })

  test('UI: send message triggers SSE render', async ({ page }) => {
    test.skip(!(await isAgentGatewayUp()), 'agent gateway not running — SSE not testable')

    await page.goto(URLs.userSpa + '/', { waitUntil: 'domcontentloaded' })
    const textarea = page.locator('textarea[placeholder*="输入你的问题"]')
    await expect(textarea).toBeVisible({ timeout: 15_000 })

    await textarea.fill('ping')

    await Promise.all([
      page.waitForURL(/\/chat\//, { timeout: 15_000 }),
      page.locator('button:has-text("发送"), button:has(i.fa-paper-plane)').first().click(),
    ])

    // 流式响应至少有 [assistant] 或纯文本回复
    await expect(page.locator('text=/assistant|\\[/')).toBeVisible({ timeout: 20_000 })
  })
})