import { test, expect, request } from '@playwright/test'
import { URLs, authHeaders } from '../fixtures/helpers'

/**
 * C-E2E-4: 创建 Agent + 编辑 + 发布 完整流程
 * @see docs/C-E2E.md §C-E2E-4
 */

const STAMP = Date.now()
const TEST_NAME = `e2e-test-agent-${STAMP}`

test.describe('C-E2E-4: agent CRUD + publish', () => {
  let agentId: number

  test('create agent', async () => {
    const ctx = await request.newContext({ baseURL: URLs.userApi, extraHTTPHeaders: authHeaders() })
    const r = await ctx.post('/api/v1/agents', {
      data: {
        name: TEST_NAME,
        description: 'e2e',
        icon: 'fa-robot',
        bg: 'bg-sky-50',
        color: 'text-sky-700',
        category: 'general',
        agentIdentityName: 'Test',
      },
    })
    expect(r.status()).toBe(200)
    const body = await r.json()
    agentId = body.id
    expect(agentId).toBeGreaterThan(0)
    await ctx.dispose()
  })

  test('edit config', async () => {
    const ctx = await request.newContext({ baseURL: URLs.userApi, extraHTTPHeaders: authHeaders() })
    const r = await ctx.put(`/api/v1/agents/${agentId}/config`, {
      data: { prompt: '你是 e2e 测试 agent', temperature: 0.5 },
    })
    expect(r.status()).toBe(200)
    await ctx.dispose()
  })

  test('publish', async () => {
    const ctx = await request.newContext({ baseURL: URLs.userApi, extraHTTPHeaders: authHeaders() })
    const r = await ctx.post(`/api/v1/agents/${agentId}/publish`)
    expect(r.status()).toBe(200)
    await ctx.dispose()
  })

  test('GET returns name match', async () => {
    const ctx = await request.newContext({ baseURL: URLs.userApi, extraHTTPHeaders: authHeaders() })
    const r = await ctx.get(`/api/v1/agents/${agentId}`)
    expect(r.status()).toBe(200)
    const d = await r.json()
    expect(d.name).toBe(TEST_NAME)
    await ctx.dispose()
  })

  test('runtime versions list has ≥1 active for this agent', async () => {
    const ctx = await request.newContext({ baseURL: URLs.userApi, extraHTTPHeaders: authHeaders() })
    const r = await ctx.get(`/api/v1/runtime/versions?agentId=${agentId}`)
    expect(r.status()).toBe(200)
    const d = await r.json()
    const active = (d.items || []).filter((v: any) => v.active)
    expect(active.length).toBeGreaterThan(0)
    await ctx.dispose()
  })
})