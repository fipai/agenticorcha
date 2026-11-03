import { test, expect, request } from '@playwright/test'
import { URLs, authHeaders, resolveAdminSpa, unfoldItems } from '../fixtures/helpers'

/**
 * C-E2E-9: 评估 / 优化 — eval run 触发 + 跑分可见
 * @see docs/C-E2E.md §C-E2E-9
 *
 * eval runs 是 gateway 端点(9998),不在 Java 上。
 * 串行 describe:trigger → list → status → cleanup 依赖 runId。
 *
 * 评分口径(与网关实现一致):没有 `actual` 的用例**不评分** —— 网关不再替
 * agent 编造回答。passRate 的分母只含真正评过分的用例。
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
        cases: [
          // 有 actual → 参与评分(expected 拆词后关键词命中)
          { id: 'q1', question: '销售?', expected: '销售 环比', actual: '上月销售环比增长 12%' },
          // 无 actual → 未评分,不进分母
          { id: 'q2', question: '销售?', expected: '销售' },
        ],
      },
    })
    expect(r.status()).toBe(200)
    const d = await r.json()
    runId = Number(d.id)
    expect(runId).toBeGreaterThan(0)
    // 只有 q1 进了评分:scoredCount=1,datasetSize=2
    expect(d.scoredCount).toBe(1)
    expect(d.datasetSize).toBe(2)
    expect(d.datasetPassed).toBe(1)
    expect(d.passRate).toBe(100)
    // 网关不再编答案 → 这条 run 不是旧版 mock 打分出来的
    expect(d.mockScored).toBe(false)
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
    // 未评分的用例结果行要有原因,不能是空字符串
    const unscored = (d.results || []).filter((x: any) => x.actual === null)
    expect(unscored.length).toBe(1)
    expect(String(unscored[0].error || '')).toContain('用例未评分')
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

  // 测试数据用完删干净 —— eval run 是写进生产 SQLite 的
  test('cleanup: delete the eval run created above', async () => {
    const ctx = await request.newContext({ baseURL: URLs.userApi, extraHTTPHeaders: authHeaders() })
    const r = await ctx.delete(`/api/v1/eval/runs/${runId}`)
    expect(r.status()).toBe(200)
    await ctx.dispose()
  })
})
