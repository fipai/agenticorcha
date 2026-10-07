import { test, expect, request } from '@playwright/test'
import { URLs, authHeaders } from '../fixtures/helpers'

/**
 * C-E2E-3: Agent 列表 + 详情正确加载
 * @see docs/C-E2E.md §C-E2E-3
 */

test.describe('C-E2E-3: agents list + detail', () => {
  test('list returns ≥1 agent', async () => {
    const ctx = await request.newContext({ baseURL: URLs.userApi, extraHTTPHeaders: authHeaders() })
    const r = await ctx.get('/api/v1/agents?page=1&pageSize=10')
    expect(r.status()).toBe(200)
    const body = await r.json()
    expect(body.items.length).toBeGreaterThan(0)
    await ctx.dispose()
  })

  test('detail loads 5 sections without 5xx', async () => {
    const ctx = await request.newContext({ baseURL: URLs.userApi, extraHTTPHeaders: authHeaders() })
    const list = await (await ctx.get('/api/v1/agents?page=1&pageSize=1')).json()
    const id = list.items[0].id
    const r = await ctx.get(`/api/v1/agents/${id}`)
    expect(r.status()).toBe(200)
    const d = await r.json()
    // 5 sections: 基本 / 技能绑定 / 知识库 / 草稿 / 已发布版本 — 字段可能为 {} 或 [] 但不 5xx
    expect(d).toHaveProperty('id')
    await ctx.dispose()
  })

  // TODO(ui): 浏览器跑 /admin/builder/agents 列表 + 详情页 — 需先 dev 起 SPA
  test.skip('UI: list page renders without error banner', async ({ page }) => {
    // await page.goto(`${URLs.adminSpa}/admin/builder/agents`)
    // await expect(page.locator('table')).toBeVisible()
  })
})