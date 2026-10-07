import { test, expect, request } from '@playwright/test'
import { URLs } from '../fixtures/helpers'

/**
 * C-E2E-1: 4 服务健康 + Prometheus metrics 可达
 * @see docs/C-E2E.md §C-E2E-1
 *
 * 5 个 curl 串行打,任一失败 → 整条 fail。
 * dev 模式无需鉴权。
 */

const HEALTH_TARGETS = [
  { name: 'execd',          url: `${URLs.userApi}/healthz` },       // execd :44772 → 已被 unified gateway 反向代理
  { name: 'unified',        url: `${URLs.userApi}/health` },        // :9998
  { name: 'agent-gateway',  url: 'http://localhost:8081/healthz' },  // :8081 — 不在 /api 路径下,直连
  { name: 'console-java',   url: `${URLs.adminApi}/actuator/health` },
]

test.describe('C-E2E-1: health + Prometheus metrics', () => {
  test('4 services health 200', async () => {
    const ctx = await request.newContext()
    try {
      for (const t of HEALTH_TARGETS) {
        const r = await ctx.get(t.url, { timeout: 5_000 })
        expect(r.status(), `${t.name} ${t.url}`).toBe(200)
        if (t.name === 'console-java') {
          const body = await r.json()
          expect(body.status, `${t.name} status`).toBe('UP')
        }
      }
    } finally {
      await ctx.dispose()
    }
  })

  test('Prometheus metrics reachable + http_requests_total present', async () => {
    const ctx = await request.newContext()
    try {
      const r = await ctx.get(`${URLs.userApi}/metrics`, { timeout: 5_000 })
      expect(r.status()).toBe(200)
      const text = await r.text()
      expect(text.split('\n')[0]).toMatch(/^# HELP http_requests_total/)
      expect(text).toMatch(/^http_requests_total\{/)
    } finally {
      await ctx.dispose()
    }
  })
})