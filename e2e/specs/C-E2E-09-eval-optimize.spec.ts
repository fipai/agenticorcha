import { test, expect, request } from '@playwright/test'
import { URLs, authHeaders, resolveAdminSpa, unfoldItems } from '../fixtures/helpers'

/**
 * C-E2E-9: 评估 / 优化 — eval run 触发 + 跑分可见
 * @see docs/C-E2E.md §C-E2E-9
 *
 * eval runs 是 gateway 端点(9998),不在 Java 上。
 * 串行 describe:trigger → list → status 依赖 runId。
 */

test.describe.serial('C-E2E-9: eval run', () => {
  let runId: number

  test('API: trigger eval', async () => {
    const ctx = await request.newContext({ baseURL: URLs.userApi, extraHTTPHeaders: authHeaders() })
    const r = await ctx.post('/api/v1/eval/runs', {
      data: {
        name: `e2e-eval-${Date.now()}`,
        targetKind: 'agent',
        targetId: 1,
        datasetName: 'e2e-5',
        cases: [{ id: 'q1', question: '销售?', expected: '销售' }],
      },
    })
    expect(r.status()).toBe(200)
    const d = await r.json()
    runId = Number(d.id)
    expect(runId).toBeGreaterThan(0)
    await ctx.dispose()
  })

  test('API: list grows', async () => {
    const ctx = await request.newContext({ baseURL: URLs.userApi, extraHTTPHeaders: authHeaders() })
    const r = await ctx.get('/api/v1/eval/runs')
    expect(r.status()).toBe(200)
    const d = await r.json()
    expect(unfoldItems(d).length).toBeGreaterThan(0)
    await ctx.dispose()
  })

  test('API: run completes (sync stub mode)', async () => {
    const ctx = await request.newContext({ baseURL: URLs.userApi, extraHTTPHeaders: authHeaders() })
    const r = await ctx.get(`/api/v1/eval/runs/${runId}`)
    expect(r.status()).toBe(200)
    const d = await r.json()
    // gateway 当前同步返回(状态直接 completed)
    expect(d.status).toBe('completed')
    expect(typeof d.passRate === 'number' || typeof d.score === 'number').toBe(true)
    await ctx.dispose()
  })

  test('UI: optimize page renders eval table or empty', async ({ page }) => {
    const adminSpa = await resolveAdminSpa(request)
    await page.goto(`${adminSpa}/admin/runtime/optimize`, { waitUntil: 'domcontentloaded' })

    await expect(page.locator('h1').first()).toBeVisible({ timeout: 15_000 })

    const runBtn = page.locator('button:has-text("跑一次 eval"), button:has-text("运行评估"), button:has-text("Run")').first()
    await expect(runBtn).toBeVisible({ timeout: 10_000 })

    // eval runs table 仅在 evalRuns.length > 0 时渲染; dev 无 eval/runs 数据 — 接受有表或无表
    // 用 h1 (页面 title) 作为 fallback 可见性 — 总渲染
    const visibleMarker = page.locator('h1, table').first()
    await expect(visibleMarker).toBeVisible({ timeout: 15_000 })
  })
})