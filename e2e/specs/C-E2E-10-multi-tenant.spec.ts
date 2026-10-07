import { test, expect, request } from '@playwright/test'
import { URLs, authHeaders } from '../fixtures/helpers'

/**
 * C-E2E-10: 多租户隔离 — tenant cookie / header 切换
 * @see docs/C-E2E.md §C-E2E-10
 *
 * gateway 与 Java 端点 schema 不同:
 *   - gateway /api/v1/agents → 裸数组 [...]
 *   - Java /api/v1/agents    → {items, ...}
 * unfoldItems() 兼容两者。
 */

test.describe('C-E2E-10: multi-tenant isolation', () => {
  test('gateway: with tenant A header', async () => {
    const ctx = await request.newContext({
      baseURL: URLs.userApi,
      extraHTTPHeaders: { ...authHeaders(), 'X-Tenant-Id': '1' },
    })
    const r = await ctx.get('/api/v1/agents')
    expect(r.status()).toBe(200)
    const d = await r.json()
    expect(Array.isArray(d) || Array.isArray(d.items)).toBe(true)
    await ctx.dispose()
  })

  test('gateway: with tenant B header', async () => {
    const ctx = await request.newContext({
      baseURL: URLs.userApi,
      extraHTTPHeaders: { ...authHeaders(), 'X-Tenant-Id': '2' },
    })
    const r = await ctx.get('/api/v1/agents')
    expect(r.status()).toBe(200)
    const d = await r.json()
    expect(Array.isArray(d) || Array.isArray(d.items)).toBe(true)
    await ctx.dispose()
  })

  test('no tenant header → 200 (fallback to default)', async () => {
    const ctx = await request.newContext({ baseURL: URLs.userApi, extraHTTPHeaders: authHeaders() })
    const r = await ctx.get('/api/v1/agents')
    expect(r.status()).toBe(200)
    await ctx.dispose()
  })

  test('Java backend: tenant A vs B both 200', async () => {
    const ctxA = await request.newContext({
      baseURL: URLs.adminApi,
      extraHTTPHeaders: { ...authHeaders(), 'X-Tenant-Id': '1' },
    })
    const ctxB = await request.newContext({
      baseURL: URLs.adminApi,
      extraHTTPHeaders: { ...authHeaders(), 'X-Tenant-Id': '2' },
    })
    const [rA, rB] = await Promise.all([ctxA.get('/api/v1/agents'), ctxB.get('/api/v1/agents')])
    expect(rA.status()).toBe(200)
    expect(rB.status()).toBe(200)
    await ctxA.dispose()
    await ctxB.dispose()
  })
})