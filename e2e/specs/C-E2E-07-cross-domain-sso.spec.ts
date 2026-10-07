import { test, expect, request } from '@playwright/test'
import { URLs } from '../fixtures/helpers'

/**
 * C-E2E-7: 跨域 cookie SSO 真实生产链路
 * @see docs/C-E2E.md §C-E2E-7
 *
 * 仅在生产域名(prod env vars)下有意义;本地指向 orcha.fipai.cn 也行,
 * 但 dev 模式 /api/v1/me 不走鉴权,401 用例只在 prod 生效。
 */

const isProd = !!process.env.PROD

test.describe('C-E2E-7: cross-domain cookie SSO', () => {
  test.skip(!isProd, 'PROD-only — set PROD=1 + USER_SPA=https://orcha.fipai.cn')

  test('GET / → 200', async () => {
    const ctx = await request.newContext({ baseURL: URLs.userSpa, ignoreHTTPSErrors: true })
    const r = await ctx.get('/')
    expect(r.status()).toBe(200)
    await ctx.dispose()
  })

  test('GET /api/v1/me (no cookie) → 401', async () => {
    const ctx = await request.newContext({ baseURL: URLs.userSpa, ignoreHTTPSErrors: true })
    const r = await ctx.get('/api/v1/me')
    expect(r.status()).toBe(401)
    await ctx.dispose()
  })

  test('GET /admin/ → 200', async () => {
    const ctx = await request.newContext({ baseURL: URLs.userSpa, ignoreHTTPSErrors: true })
    const r = await ctx.get('/admin/')
    expect(r.status()).toBe(200)
    await ctx.dispose()
  })

  test('GET /admin/api/v1/me (no cookie) → 401', async () => {
    const ctx = await request.newContext({ baseURL: URLs.userSpa, ignoreHTTPSErrors: true })
    const r = await ctx.get('/admin/api/v1/me')
    expect(r.status()).toBe(401)
    await ctx.dispose()
  })
})