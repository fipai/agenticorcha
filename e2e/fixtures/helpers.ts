import { APIRequestContext } from '@playwright/test'

/**
 * Shared URLs — 跟 playwright.config.ts 保持一致。
 * spec 改 baseURL 时从这里读,避免散落硬编码。
 */
export const URLs = {
  userApi:  process.env.USER_API  ?? 'http://localhost:9998',
  adminApi: process.env.ADMIN_API ?? 'http://localhost:8088',
  userSpa:  process.env.USER_SPA  ?? 'http://localhost:5173',
  adminSpa: process.env.ADMIN_SPA ?? 'http://localhost:5174',
}

export const INTERNAL_TOKEN = process.env.INTERNAL_TOKEN ?? 'dev-internal-123'

/**
 * dev 模式免鉴权,直接 GET /api/v1/me 拿当前 mock 用户。
 * 生产模式需先登录拿 cookie。
 */
export async function fetchMe(req: APIRequestContext, base = URLs.userApi) {
  const r = await req.get(`${base}/api/v1/me`)
  if (!r.ok()) throw new Error(`/api/v1/me failed: ${r.status()} ${await r.text()}`)
  return r.json()
}

export function authHeaders() {
  return { 'X-Internal-Token': INTERNAL_TOKEN }
}