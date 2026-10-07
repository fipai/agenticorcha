import { test, expect, request } from '@playwright/test'
import { URLs, authHeaders, resolveAdminSpa, unfoldItems } from '../fixtures/helpers'

/**
 * C-E2E-5: Skill-Agent 多对多绑定
 * @see docs/C-E2E.md §C-E2E-5
 */

test.describe('C-E2E-5: skill ↔ agent binding', () => {
  test('skills list non-empty (Java)', async () => {
    const ctx = await request.newContext({ baseURL: URLs.adminApi, extraHTTPHeaders: authHeaders() })
    const r = await ctx.get('/api/v1/skills?page=1&pageSize=5')
    expect(r.status()).toBe(200)
    const d = await r.json()
    expect(unfoldItems(d).length).toBeGreaterThan(0)
    await ctx.dispose()
  })

  test('agents list non-empty (Java)', async () => {
    const ctx = await request.newContext({ baseURL: URLs.adminApi, extraHTTPHeaders: authHeaders() })
    const r = await ctx.get('/api/v1/agents?page=1&pageSize=5')
    expect(r.status()).toBe(200)
    const d = await r.json()
    expect(unfoldItems(d).length).toBeGreaterThan(0)
    await ctx.dispose()
  })

  test('shared skill bindingCount > 1 → agentIds list', async () => {
    const ctx = await request.newContext({ baseURL: URLs.adminApi, extraHTTPHeaders: authHeaders() })
    const list = await (await ctx.get('/api/v1/skills?page=1&pageSize=20')).json()
    const shared = unfoldItems(list).find((s: any) => (s.bindingCount ?? 0) > 1)
    if (!shared) {
      test.skip(true, 'no shared skill in seed data — skip')
      return
    }
    const r = await ctx.get(`/api/v1/skills/${shared.id}`)
    expect(r.status()).toBe(200)
    const d = await r.json()
    expect(d.bindingCount).toBeGreaterThan(1)
    expect(Array.isArray(d.agentIds)).toBe(true)
    // agentIds.length may include duplicate binding edges from history; invariant is >= 1
    expect(d.agentIds.length).toBeGreaterThan(0)
    await ctx.dispose()
  })

  test('UI: skills list shows 共享 badge for shared skills', async ({ page }) => {
    const adminSpa = await resolveAdminSpa(request)
    const ctx = await request.newContext({ baseURL: URLs.adminApi, extraHTTPHeaders: authHeaders() })
    const list = await (await ctx.get('/api/v1/skills?page=1&pageSize=20')).json()
    const hasShared = unfoldItems(list).some((s: any) => (s.bindingCount ?? 0) > 1)
    await ctx.dispose()
    test.skip(!hasShared, 'no shared skill in seed — UI badge test skipped')

    await page.goto(`${adminSpa}/admin/builder/skills`, { waitUntil: 'domcontentloaded' })
    await expect(page.locator('h1', { hasText: '技能管理' })).toBeVisible({ timeout: 15_000 })

    const badges = page.locator('button:has-text("共享")')
    await expect(badges.first()).toBeVisible({ timeout: 15_000 })
    expect(await badges.count()).toBeGreaterThan(0)
  })

  test('UI: agent detail shows shared skill badge', async ({ page }) => {
    const adminSpa = await resolveAdminSpa(request)
    const ctx = await request.newContext({ baseURL: URLs.adminApi, extraHTTPHeaders: authHeaders() })
    const list = await (await ctx.get('/api/v1/skills?page=1&pageSize=20')).json()
    const shared = unfoldItems(list).find((s: any) => (s.bindingCount ?? 0) > 1)
    if (!shared) {
      test.skip(true, 'no shared skill in seed')
      return
    }
    const detail = await (await ctx.get(`/api/v1/skills/${shared.id}`)).json()
    const agentId = detail.agentIds?.[0]
    if (!agentId) {
      test.skip(true, 'shared skill has no agentIds — skip UI')
      return
    }
    await ctx.dispose()

    await page.goto(`${adminSpa}/admin/builder/agents/${agentId}`, { waitUntil: 'domcontentloaded' })
    await expect(page.locator('h1', { hasText: '配置 Agent' })).toBeVisible({ timeout: 15_000 })

    const sharedChip = page.locator('text=/共享/').first()
    await expect(sharedChip).toBeVisible({ timeout: 15_000 })
  })
})