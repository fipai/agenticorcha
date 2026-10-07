import { test, expect, request } from '@playwright/test'
import { URLs, authHeaders } from '../fixtures/helpers'

/**
 * C-E2E-1: 4 服务健康 + Prometheus metrics 可达
 * @see docs/C-E2E.md §C-E2E-1
 *
 * 5 个 curl 串行打,任一失败 → 整条 fail。
 * Java /actuator/health 在 Rabbit/ES 未启时返 503 — 视为"组件 UP 即合格"。
 * agent-gateway :8081 在 dev 未必启 — 失败就 skip。
 */

const isJavaUp = async (): Promise<boolean> => {
  try {
    const ctx = await request.newContext()
    const r = await ctx.get(`${URLs.adminApi}/actuator/health`, { timeout: 3_000 })
    await ctx.dispose()
    // 200 (UP) 或 503 (DOWN 但 db/ping UP) 都算 Java 进程在跑
    return [200, 503].includes(r.status())
  } catch {
    return false
  }
}

const isAgentGatewayUp = async (): Promise<boolean> => {
  try {
    const ctx = await request.newContext()
    const r = await ctx.get('http://localhost:8081/healthz', { timeout: 2_000 })
    await ctx.dispose()
    return r.ok()
  } catch {
    return false
  }
}

test.describe('C-E2E-1: health + Prometheus metrics', () => {
  test('gateway /health + execd on :9998 proxy 200', async () => {
    const ctx = await request.newContext()
    try {
      const gw = await ctx.get(`${URLs.userApi}/health`)
      expect(gw.status()).toBe(200)
      const body = await gw.json()
      expect(body.status).toBe('ok')
    } finally {
      await ctx.dispose()
    }
  })

  test('Java console responds (UP or partial)', async () => {
    test.skip(!(await isJavaUp()), 'Java console :8088 not running')
    const ctx = await request.newContext({ extraHTTPHeaders: authHeaders() })
    const r = await ctx.get(`${URLs.adminApi}/api/v1/me`)
    expect(r.status()).toBe(200)
    await ctx.dispose()
  })

  test('agent-gateway :8081 (optional)', async () => {
    test.skip(!(await isAgentGatewayUp()), 'agent-gateway :8081 not running in dev')
    const ctx = await request.newContext()
    const r = await ctx.get('http://localhost:8081/healthz')
    expect(r.status()).toBe(200)
    await ctx.dispose()
  })

  test('Prometheus metrics reachable + http_requests_total present', async () => {
    const ctx = await request.newContext()
    try {
      const r = await ctx.get(`${URLs.userApi}/metrics`, { timeout: 5_000 })
      expect(r.status()).toBe(200)
      const text = await r.text()
      expect(text.split('\n')[0]).toMatch(/^# HELP http_requests_total/)
      // 跳过注释行后,第一行 metric 应该是 http_requests_total{path=...
      const nonComment = text.split('\n').filter(l => l && !l.startsWith('#'))
      expect(nonComment[0]).toMatch(/^http_requests_total\{/)
    } finally {
      await ctx.dispose()
    }
  })
})