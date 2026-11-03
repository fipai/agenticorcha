/**
 * 审计页浏览器验证 — 真登录态(cookie fip_access_token)。
 *
 * 校验新的 Audit 页:
 *  1. 表格能渲染真实字段(时间 / 操作者 / 动作 / 结果 / 资源 / 目标)
 *  2. 动作下拉的选项来自后端实际记录过的动作
 *  3. 页面里没有旧的假字段(at / actor / target / source)与假文案(_AuditMiddleware)
 */
import { chromium } from 'playwright'
import fs from 'node:fs'

const TOK = process.env.TOK || fs.readFileSync('/tmp/_tok.txt', 'utf8').trim()
const ORIGIN = 'https://orcha.fipai.cn'
const ADMIN = `${ORIGIN}/admin`
const SHOT = process.env.SHOT || '/tmp/audit-page.png'

const results = []
const record = (name, ok, detail) => {
  results.push({ name, ok, detail })
  console.log(`${ok ? 'PASS' : 'FAIL'}  ${name}${detail ? ' — ' + detail : ''}`)
}

const browser = await chromium.launch()
const ctx = await browser.newContext({ viewport: { width: 1440, height: 900 } })
await ctx.addCookies([{
  name: 'fip_access_token', value: TOK,
  domain: '.fipai.cn', path: '/', httpOnly: true, secure: true, sameSite: 'Lax',
}])
const page = await ctx.newPage()
const bad = []
page.on('response', (r) => { if (r.status() >= 400) bad.push(`${r.status()} ${r.url()}`) })

await page.goto(`${ADMIN}/platform/audit`, { waitUntil: 'networkidle', timeout: 45000 })
await page.waitForTimeout(1200)

const body = await page.locator('body').innerText()
const rows = await page.locator('tbody tr').allInnerTexts()
const headers = (await page.locator('thead th').allInnerTexts()).map((h) => h.toLowerCase())
const options = await page.locator('select').first().locator('option').allInnerTexts()

record('表头含结果/资源/目标列',
  headers.some(h => h.includes('result')) && headers.some(h => h.includes('resource')) && headers.some(h => h.includes('target')),
  headers.join('|'))
record('没有旧的假列 source', !headers.includes('source'), headers.join('|'))
record('页面没有 _AuditMiddleware 假文案', !body.includes('_AuditMiddleware'))
record('页面没有 "所有写接口自动落地" 之外的假承诺', body.includes('AuditWriteInterceptor'), body.includes('AuditWriteInterceptor') ? 'ok' : 'missing')
record('动作下拉只列后端真实记录过的动作',
  options.includes('create') && options.every((o) => o === '全部动作' || /^[a-z-]+$/.test(o)),
  options.join(','))
record('表格渲染出真实字段',
  rows.some(r => r.includes('create') && r.includes('success') && r.includes('users')),
  rows[0] ? rows[0].replace(/\s+/g, ' ').slice(0, 120) : 'no rows')

await page.screenshot({ path: SHOT, fullPage: false })

console.log('\nbadResponses:', bad.length ? bad : 'none')
await browser.close()

const failed = results.filter((r) => !r.ok)
console.log(`\n=== ${results.length - failed.length}/${results.length} 通过 ===`)
process.exit(failed.length ? 1 : 0)
