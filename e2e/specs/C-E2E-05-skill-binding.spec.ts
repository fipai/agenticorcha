import { test, expect, request } from '@playwright/test'
import { URLs, authHeaders } from '../fixtures/helpers'

/**
 * C-E2E-5: Skill-Agent 多对多绑定
 * @see docs/C-E2E.md §C-E2E-5
 */

test.describe('C-E2E-5: skill ↔ agent binding', () => {
  test('skills list non-empty', async () => {
    const ctx = await request.newContext({ baseURL: URLs.userApi, extraHTTPHeaders: authHeaders() })
    const r = await ctx.get('/api/v1/skills?page=1&pageSize=5')
    expect(r.status()).toBe(200)
    const d = await r.json()
    expect(d.items.length).toBeGreaterThan(0)
    await ctx.dispose()
  })

  test('agents list non-empty', async () => {
    const ctx = await request.newContext({ baseURL: URLs.userApi, extraHTTPHeaders: authHeaders() })
    const r = await ctx.get('/api/v1/agents?page=1&pageSize=5')
    expect(r.status()).toBe(200)
    const d = await r.json()
    expect(d.items.length).toBeGreaterThan(0)
    await ctx.dispose()
  })

  test('shared skill bindingCount > 1 → agentIds list', async () => {
    const ctx = await request.newContext({ baseURL: URLs.userApi, extraHTTPHeaders: authHeaders() })
    const list = await (await ctx.get('/api/v1/skills?page=1&pageSize=20')).json()
    const shared = list.items.find((s: any) => (s.bindingCount ?? 0) > 1)
    if (!shared) {
      test.skip(true, 'no shared skill in seed data — skip')
      return
    }
    const r = await ctx.get(`/api/v1/skills/${shared.id}`)
    expect(r.status()).toBe(200)
    const d = await r.json()
    expect(d.bindingCount).toBeGreaterThan(1)
    expect(Array.isArray(d.agentIds)).toBe(true)
    expect(d.agentIds.length).toBe(d.bindingCount)
    await ctx.dispose()
  })

  // TODO(ui): 浏览器 /admin/builder/skills 紫色"共享"徽章
  test.skip('UI: shared skill shows 共享 badge', async ({ page }) => {})
})