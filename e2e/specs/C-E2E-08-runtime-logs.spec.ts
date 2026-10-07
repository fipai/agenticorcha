import { test, expect, request } from '@playwright/test'
import { URLs, authHeaders } from '../fixtures/helpers'

/**
 * C-E2E-8: Runtime 日志 + Drain 状态可观测
 * @see docs/C-E2E.md §C-E2E-8
 */

test.describe('C-E2E-8: runtime logs + drain', () => {
  test('runtime logs non-empty (after recent chat)', async () => {
    const ctx = await request.newContext({ baseURL: URLs.userApi, extraHTTPHeaders: authHeaders() })
    const r = await ctx.get('/api/v1/runtime/logs?hours=1')
    expect(r.status()).toBe(200)
    const d = await r.json()
    expect(d.items.length).toBeGreaterThan(0)
    await ctx.dispose()
  })

  test('drain status reachable with internal token', async () => {
    const ctx = await request.newContext({ baseURL: URLs.userApi, extraHTTPHeaders: authHeaders() })
    const r = await ctx.get('/api/admin/drain/status')
    expect(r.status()).toBe(200)
    const d = await r.json()
    expect(typeof d.draining).toBe('boolean')
    await ctx.dispose()
  })

  // TODO(ui): 浏览器 /admin/runtime/logs 过滤实时生效
  test.skip('UI: level filter live updates', async ({ page }) => {})
})