import { test, expect, request } from '@playwright/test'
import { URLs, authHeaders, resolveAdminSpa, unfoldItems } from '../fixtures/helpers'

/**
 * C-E2E-8: Runtime 日志 + Drain 状态可观测
 * @see docs/C-E2E.md §C-E2E-8
 */

test.describe('C-E2E-8: runtime logs + drain', () => {
  test('runtime logs endpoint reachable (Java)', async () => {
    const ctx = await request.newContext({ baseURL: URLs.adminApi, extraHTTPHeaders: authHeaders() })
    const r = await ctx.get('/api/v1/runtime/logs?hours=1')
    expect(r.status()).toBe(200)
    const d = await r.json()
    // 无最近活动可能为空数组,只断言 endpoint 不 5xx 且 items 是数组
    expect(Array.isArray(d.items)).toBe(true)
    await ctx.dispose()
  })

  test('drain status reachable via Java', async () => {
    // /api/v1/admin/drain/* 在 Java console backend (FipAdminClient → gateway drain/start)
    // 注意:实际状态由 agent-gateway :8081 决定, dev 环境若没启 :8081 → 返 502 FIP_UNREACHABLE,
    // 这证明 Java 路由存在 + FipAdminClient 已配 — 不是失败。
    const ctx = await request.newContext({ baseURL: URLs.adminApi, extraHTTPHeaders: authHeaders() })
    const r = await ctx.get('/api/v1/admin/drain/status')
    expect([200, 502]).toContain(r.status())
    if (r.status() === 200) {
      const d = await r.json()
      expect(typeof d.draining).toBe('boolean')
    } else {
      // 502 时验证 body 是结构化 FIP_UNREACHABLE 而不是 500
      const d = await r.json()
      expect(d.errorCode).toBe('FIP_UNREACHABLE')
    }
    await ctx.dispose()
  })

  test('UI: runtime logs page renders + level select visible', async ({ page }) => {
    const adminSpa = await resolveAdminSpa(request)
    await page.goto(`${adminSpa}/admin/runtime/logs`, { waitUntil: 'domcontentloaded' })

    await expect(page.locator('h1', { hasText: '运行记录' })).toBeVisible({ timeout: 15_000 })

    // 时间窗 select + level select 都存在
    const selects = page.locator('select')
    await expect(selects).toHaveCount(2, { timeout: 5_000 })

    // 切 level 到 ERROR — 触发 reload
    const levelSelect = selects.nth(1)
    await levelSelect.selectOption('ERROR')
    await page.waitForTimeout(1_500)

    // 表格仍然渲染(空数组也可)
    const table = page.locator('table')
    await expect(table).toBeVisible({ timeout: 5_000 })
  })

  test('UI: gateway page shows drain-related text', async ({ page }) => {
    const adminSpa = await resolveAdminSpa(request)
    await page.goto(`${adminSpa}/admin/runtime/gateway`, { waitUntil: 'domcontentloaded' })

    await expect(page.locator('h1').first()).toBeVisible({ timeout: 15_000 })

    const drainText = page.locator('text=/drain|Drain|网关限流|限流|channel/').first()
    await expect(drainText).toBeVisible({ timeout: 15_000 })
  })
})