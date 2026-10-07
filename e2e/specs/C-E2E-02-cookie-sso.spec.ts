import { test, expect, request } from '@playwright/test'
import { URLs, fetchMe } from '../fixtures/helpers'

/**
 * C-E2E-2: cookie SSO + /api/v1/me 返回用户信息
 * @see docs/C-E2E.md §C-E2E-2
 *
 * dev 模式免鉴权直接测 /api/v1/me;生产模式需真实 cookie,留 UI step。
 */

test.describe('C-E2E-2: cookie SSO + /api/v1/me', () => {
  test('dev mode: /api/v1/me returns user', async () => {
    const me = await fetchMe(request)
    expect(me).toHaveProperty('id')
    expect(me).toHaveProperty('name')
    expect(me).toHaveProperty('email')
    expect(me).toHaveProperty('roles')
    expect(Array.isArray(me.roles)).toBe(true)
    expect(me.roles.length).toBeGreaterThan(0)
  })

  test('admin Java backend /api/v1/me (dev)', async () => {
    const ctx = await request.newContext({ baseURL: URLs.adminApi })
    const r = await ctx.get('/api/v1/me')
    // admin 也可能 401(未配 dev 模式),两种都接受,只要不 5xx
    expect([200, 401]).toContain(r.status())
    await ctx.dispose()
  })

  // TODO(prod): 真实生产环境 cookie SSO 端到端 — 需 mock 登录页
  test.skip('prod mode: cookie carries across subdomains', async ({ page }) => {
    // await page.goto(`${URLs.userSpa}/`)
    // await page.context().addCookies([{ name: 'fip_access_token', value: '...', domain: '.fipai.cn', httpOnly: true }])
    // const r = await page.request.get(`${URLs.userSpa}/api/v1/me`)
    // expect(r.status()).toBe(200)
  })
})