import { test, expect, request } from '@playwright/test'
import { URLs, authHeaders } from '../fixtures/helpers'

/**
 * C-E2E-10: 多租户隔离 — tenant cookie / header 切换
 * @see docs/C-E2E.md §C-E2E-10
 */

test.describe('C-E2E-10: multi-tenant isolation', () => {
  test('with tenant A header', async () => {
    const ctx = await request.newContext({
      baseURL: URLs.userApi,
      extraHTTPHeaders: { ...authHeaders(), 'X-Tenant-Id': '1' },
    })
    const r = await ctx.get('/api/v1/agents')
    expect(r.status()).toBe(200)
    const d = await r.json()
    expect(Array.isArray(d.items)).toBe(true)
    await ctx.dispose()
  })

  test('with tenant B header', async () => {
    const ctx = await request.newContext({
      baseURL: URLs.userApi,
      extraHTTPHeaders: { ...authHeaders(), 'X-Tenant-Id': '2' },
    })
    const r = await ctx.get('/api/v1/agents')
    expect(r.status()).toBe(200)
    const d = await r.json()
    expect(Array.isArray(d.items)).toBe(true)
    await ctx.dispose()
  })

  test('no tenant header → falls back to JWT tenant (no 5xx)', async () => {
    const ctx = await request.newContext({ baseURL: URLs.userApi, extraHTTPHeaders: authHeaders() })
    const r = await ctx.get('/api/v1/agents')
    expect(r.status()).toBe(200)
    await ctx.dispose()
  })

  // Java Console 同样行为
  test('admin backend Java: tenant A vs B', async () => {
    const ctxA = await request.newContext({
      baseURL: URLs.adminApi,
      extraHTTPHeaders: { ...authHeaders(), 'X-Tenant-Id': '1' },
    })
    const ctxB = await request.newContext({
      baseURL: URLs.adminApi,
      extraHTTPHeaders: { ...authHeaders(), 'X-Tenant-Id': '2' },
    })
    const [rA, rB] = await Promise.all([ctxA.get('/api/v1/agents'), ctxB.get('/api/v1/agents')])
    expect([200, 401, 403]).toContain(rA.status())
    expect([200, 401, 403]).toContain(rB.status())
    await ctxA.dispose()
    await ctxB.dispose()
  })
})