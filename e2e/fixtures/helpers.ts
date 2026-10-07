import { APIRequestContext, request as pwRequest } from '@playwright/test'

/**
 * Shared URLs — 跟 playwright.config.ts 保持一致。
 */
export const URLs = {
  userApi:  process.env.USER_API  ?? 'http://localhost:9998',   // Python gateway
  adminApi: process.env.ADMIN_API ?? 'http://localhost:8088',   // Java console
  userSpa:  process.env.USER_SPA  ?? 'http://localhost:3000',
  adminSpa: process.env.ADMIN_SPA ?? null,                       // 由 resolveAdminSpa() 探测
}

export const INTERNAL_TOKEN = process.env.INTERNAL_TOKEN ?? 'dev-internal-123'

/**
 * endpoint → backend 映射。M6 之后部分 endpoint 拆到 Java,部分留在 gateway:
 *   - agents / skills / runtime versions / runtime logs / audit logs → Java (8088)
 *   - chat / eval runs → gateway (9998) (代理到 agent service)
 *   - /api/v1/me → 都有,gateway 是 anonymous user,Java 是 MOCK dev_admin
 *
 * 选错 backend 会拿到 404 或不同 schema。
 */
export const Endpoints = {
  agents:        'admin',   // Java
  skills:        'admin',
  runtimeVersions: 'admin',
  runtimeLogs:   'admin',
  auditLogs:     'admin',
  chat:          'user',    // gateway
  evalRuns:       'user',
  drainStatus:   'user',
  meJava:        'admin',
  meGateway:     'user',
}

export function baseFor(kind: 'user' | 'admin'): string {
  return kind === 'user' ? URLs.userApi : URLs.adminApi
}

/**
 * 探测 admin SPA 真实端口 — Vite 3001 占用时落到 3002/3003。
 * 同时验证返回内容是 orcha console-frontend,不是其他项目(reader-agent 等)
 * 占着 3001 的同源 Vite — 通过页面里是否有 "智能体" 导航来区分。
 */
let _adminSpaCache: string | null = null
export async function resolveAdminSpa(req: typeof pwRequest): Promise<string> {
  if (URLs.adminSpa) return URLs.adminSpa
  if (_adminSpaCache) return _adminSpaCache
  const ctx = await req.newContext()
  try {
    for (const port of [3002, 3001, 3003]) {
      // 先看 /admin/ 200,再 fetch SPA HTML 验证是 orcha
      const r = await ctx.get(`http://localhost:${port}/admin/`, { timeout: 2_000 })
      if (!r.ok()) continue
      const html = await r.text()
      // 或cha Vite 模板带 vite client + /src/main.jsx;reader-agent 不带.
      // 更稳的检测 — 通过 SPA 运行时 DOM (依赖 React Router):访问 /admin/api/v1/me 应 200
      const meR = await ctx.get(`http://localhost:${port}/api/v1/me`, { timeout: 2_000 })
      if (meR.ok()) {
        _adminSpaCache = `http://localhost:${port}`
        return _adminSpaCache
      }
    }
  } finally {
    await ctx.dispose()
  }
  throw new Error('orcha admin SPA not reachable on 3001/3002/3003 — start with `cd console-frontend && pnpm dev`')
}

/**
 * Java 分页响应 `{items, total, page, pageSize, totalPages, hasNext}`
 * gateway 部分 endpoint 直接返回 `[...]`。
 * 此 helper 接受任一格式,统一返回数组。
 */
export function unfoldItems(d: any): any[] {
  if (Array.isArray(d)) return d
  if (d && Array.isArray(d.items)) return d.items
  return []
}

/**
 * dev 模式免鉴权,直接 GET /api/v1/me 拿当前 mock 用户。
 */
export async function fetchMe(req: APIRequestContext, base = URLs.userApi) {
  const r = await req.get(`${base}/api/v1/me`)
  if (!r.ok()) throw new Error(`/api/v1/me failed: ${r.status()} ${await r.text()}`)
  return r.json()
}

export function authHeaders() {
  return { 'X-Internal-Token': INTERNAL_TOKEN }
}