import { test, expect, request } from '@playwright/test'
import { URLs, resolveAdminSpa } from '../fixtures/helpers'

/**
 * C-E2E-2: cookie SSO + /api/v1/me 返回用户信息
 * @see docs/C-E2E.md §C-E2E-2
 */

test.describe('C-E2E-2: cookie SSO + /api/v1/me', () => {
  test('gateway /api/v1/me (dev anonymous)', async () => {
    const ctx = await request.newContext({ baseURL: URLs.userApi })
    const r = await ctx.get('/api/v1/me')
    expect(r.status()).toBe(200)
    const d = await r.json()
    // gateway dev 模式无 cookie → anonymous user (id=null, auth_mode=anonymous)
    expect(d.auth_mode).toBe('anonymous')
    expect(d).toHaveProperty('roles')
    expect(Array.isArray(d.roles)).toBe(true)
    await ctx.dispose()
  })

  test('admin Java backend /api/v1/me (MOCK dev_admin)', async () => {
    const ctx = await request.newContext({ baseURL: URLs.adminApi })
    const r = await ctx.get('/api/v1/me')
    expect(r.status()).toBe(200)
    const d = await r.json()
    expect(d.authenticated).toBe(true)
    expect(d.userId).toBe('dev_admin')
    expect(Array.isArray(d.platformRoles)).toBe(true)
    expect(d.platformRoles).toContain('platform_admin')
    await ctx.dispose()
  })

  test('admin SPA loads /admin/ + sidebar without redirect to home.fipai.cn', async ({ page }) => {
    const adminSpa = await resolveAdminSpa(request)
    await page.goto(`${adminSpa}/admin/`, { waitUntil: 'domcontentloaded' })

    // 等 React 应用挂上 — sidebar 含 "智能体" 链接
    await expect(page.locator('a', { hasText: '智能体' }).first()).toBeVisible({ timeout: 15_000 })

    // 关键:不能跳到 home.fipai.cn — dev MOCK 应直通
    expect(page.url()).toContain(adminSpa)

    // 同时验证:页面 fetchCurrentUser 拿到了 MOCK 用户
    const meRes = await page.request.get(`${adminSpa}/api/v1/me`)
    expect(meRes.status()).toBe(200)
    const me = await meRes.json()
    expect(me.authenticated).toBe(true)
  })

  // PROD-only
  test.skip('prod mode: cookie carries across subdomains', async () => {})
})