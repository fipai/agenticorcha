import { test, expect, request } from '@playwright/test'
import { URLs, authHeaders, resolveAdminSpa, unfoldItems } from '../fixtures/helpers'

/**
 * C-E2E-3: Agent 列表 + 详情正确加载
 * @see docs/C-E2E.md §C-E2E-3
 */

test.describe('C-E2E-3: agents list + detail', () => {
  test('list returns ≥1 agent (Java console)', async () => {
    const ctx = await request.newContext({ baseURL: URLs.adminApi, extraHTTPHeaders: authHeaders() })
    const r = await ctx.get('/api/v1/agents?page=1&pageSize=10')
    expect(r.status()).toBe(200)
    const body = await r.json()
    expect(unfoldItems(body).length).toBeGreaterThan(0)
    await ctx.dispose()
  })

  test('detail loads without 5xx (Java console)', async () => {
    const ctx = await request.newContext({ baseURL: URLs.adminApi, extraHTTPHeaders: authHeaders() })
    const list = await (await ctx.get('/api/v1/agents?page=1&pageSize=1')).json()
    const id = unfoldItems(list)[0].id
    const r = await ctx.get(`/api/v1/agents/${id}`)
    expect(r.status()).toBe(200)
    await ctx.dispose()
  })

  test('UI: list page renders without red error banner', async ({ page }) => {
    const adminSpa = await resolveAdminSpa(request)
    await page.goto(`${adminSpa}/admin/builder/agents`, { waitUntil: 'domcontentloaded' })

    await expect(page.locator('h1', { hasText: '智能体列表' })).toBeVisible({ timeout: 15_000 })

    // 列表非空
    await expect(page.locator('table tbody tr').first()).toBeVisible({ timeout: 15_000 })
    // 红 banner / empty 不在
    await expect(page.locator('text=加载失败')).toHaveCount(0)
    await expect(page.locator('text=暂无数据')).toHaveCount(0)
  })

  test('UI: detail page form fields render', async ({ page }) => {
    const adminSpa = await resolveAdminSpa(request)
    const ctx = await request.newContext({ baseURL: URLs.adminApi, extraHTTPHeaders: authHeaders() })
    const list = await (await ctx.get('/api/v1/agents?page=1&pageSize=1')).json()
    await ctx.dispose()

    const id = unfoldItems(list)[0].id
    await page.goto(`${adminSpa}/admin/builder/agents/${id}`, { waitUntil: 'domcontentloaded' })

    await expect(page.locator('h1', { hasText: '配置 Agent' })).toBeVisible({ timeout: 15_000 })
    await expect(page.locator('label', { hasText: '名称' })).toBeVisible()
    await expect(page.locator('label', { hasText: 'System Prompt' })).toBeVisible()
    await expect(page.locator('label', { hasText: 'Temperature' })).toBeVisible()
    await expect(page.locator('text=加载失败')).toHaveCount(0)
  })
})