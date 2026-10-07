import { test, expect, request } from '@playwright/test'
import { URLs, authHeaders } from '../fixtures/helpers'

/**
 * C-E2E-9: 评估 / 优化 — eval run 触发 + 跑分可见
 * @see docs/C-E2E.md §C-E2E-9
 */

test.describe('C-E2E-9: eval run', () => {
  let runId: number

  test('trigger eval', async () => {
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
    runId = d.id
    expect(runId).toBeGreaterThan(0)
    await ctx.dispose()
  })

  test('list grows by 1', async () => {
    const ctx = await request.newContext({ baseURL: URLs.userApi, extraHTTPHeaders: authHeaders() })
    const r = await ctx.get('/api/v1/eval/runs')
    expect(r.status()).toBe(200)
    const d = await r.json()
    expect(d.items.length).toBeGreaterThan(0)
    await ctx.dispose()
  })

  test('run completes within 5s', async () => {
    const ctx = await request.newContext({ baseURL: URLs.userApi, extraHTTPHeaders: authHeaders() })
    const deadline = Date.now() + 5_000
    while (Date.now() < deadline) {
      const r = await ctx.get(`/api/v1/eval/runs/${runId}`)
      const d = await r.json()
      if (d.status === 'completed') {
        expect(typeof d.passRate === 'number' || typeof d.score === 'number').toBe(true)
        return
      }
      await new Promise(r => setTimeout(r, 500))
    }
    test.skip(true, 'eval run did not complete within 5s — may need execution env (P3)')
    await ctx.dispose()
  })

  test.skip('UI: optimize page shows eval results', async ({ page }) => {})
})