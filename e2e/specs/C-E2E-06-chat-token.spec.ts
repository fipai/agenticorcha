import { test, expect, request } from '@playwright/test'
import { URLs, authHeaders } from '../fixtures/helpers'

/**
 * C-E2E-6: 用户面 chat 流式 + token 用量上报
 * @see docs/C-E2E.md §C-E2E-6
 */

test.describe('C-E2E-6: chat stream + token_usage', () => {
  test('POST /api/v1/chat returns SSE stream', async () => {
    const ctx = await request.newContext({ baseURL: URLs.userApi, extraHTTPHeaders: authHeaders() })
    const r = await ctx.post('/api/v1/chat', {
      data: { session_id: `e2e-conv-${Date.now()}`, message: 'hi', model_name: 'default', user_id: 1 },
      timeout: 15_000,
    })
    expect(r.status()).toBe(200)
    const buf = await r.body()
    const text = buf.toString('utf-8')
    // SSE 事件至少包含 start / assistant
    expect(text).toMatch(/\[start\]/)
    expect(text).toMatch(/\[assistant\]/)
    await ctx.dispose()
  })

  test('dashboard analytics tokenUsage.last_24h > 0', async () => {
    const ctx = await request.newContext({ baseURL: URLs.userApi, extraHTTPHeaders: authHeaders() })
    const r = await ctx.get('/api/v1/dashboard/analytics?days=1')
    expect(r.status()).toBe(200)
    const d = await r.json()
    expect(d.tokenUsage).toBeDefined()
    expect(d.tokenUsage.last_24h.total_tokens).toBeGreaterThan(0)
    await ctx.dispose()
  })

  // TODO(ui): 用户面 SPA 浏览器跑 chat → 看 SSE 流式渲染
  test.skip('UI: chat stream renders end-to-end', async ({ page }) => {})
})