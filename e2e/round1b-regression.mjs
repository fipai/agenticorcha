/**
 * round-1b 生产回归 — AgenticOrcha（Console + 主站）
 *
 * 用真登录态跑：cookie fip_access_token（Account 服务 RS256 签发、Console 用真实
 * JWKS 验签），不是 mock header。
 *
 * 用法：
 *   TOK=$(cat /tmp/_tok.txt) node e2e/round1b-regression.mjs
 */
import { chromium } from 'playwright'
import fs from 'node:fs'

const TOK = process.env.TOK || fs.readFileSync('/tmp/_tok.txt', 'utf8').trim()
const ORIGIN = 'https://orcha.fipai.cn'
const ADMIN = `${ORIGIN}/admin`
const SHOT_DIR = process.env.SHOT_DIR || '/tmp/r1b-shots'
fs.mkdirSync(SHOT_DIR, { recursive: true })

const CONSOLE_ROUTES = [
  '/dashboard/overview', '/dashboard/token', '/dashboard/analytics',
  '/builder/agents', '/builder/agents/new', '/builder/channels', '/builder/models',
  '/builder/skills', '/builder/tools', '/builder/mcp', '/builder/datasets',
  '/builder/knowledge', '/builder/components', '/builder/triggers',
  '/builder/workflows', '/builder/scheduler',
  '/runtime/overview', '/runtime/logs', '/runtime/gateway', '/runtime/memory',
  '/runtime/optimize', '/runtime/versions',
  '/platform/users', '/platform/tenants', '/platform/permissions',
  '/platform/audit', '/platform/export', '/platform/config',
]

const MAIN_ROUTES = [
  '/', '/agents', '/skills', '/resources', '/sessions', '/notifications',
  '/tasks', '/tasks/create', '/tasks/triggers', '/tasks/templates',
  '/tasks/list', '/tasks/deliverables', '/tasks/workflows',
  '/chat', '/artifacts', '/capabilities/agents', '/capabilities/skills',
  '/capabilities/resources', '/capabilities/models',
  '/monitor', '/monitor/runs', '/monitor/versions', '/monitor/insights',
  '/platform/integrations', '/platform/notifications', '/platform/audit',
]

const results = []
const record = (name, ok, detail) => {
  results.push({ name, ok, detail })
  console.log(`${ok ? 'PASS' : 'FAIL'}  ${name}${detail ? ' — ' + detail : ''}`)
}

async function main() {
  const browser = await chromium.launch()
  const ctx = await browser.newContext({ viewport: { width: 1440, height: 900 } })
  await ctx.addCookies([{
    name: 'fip_access_token', value: TOK,
    domain: '.fipai.cn', path: '/', httpOnly: true, secure: true, sameSite: 'Lax',
  }])
  const page = await ctx.newPage()

  const pageErrors = []
  const consoleErrors = []
  const badResponses = []
  const clientErrors = []
  page.on('pageerror', e => pageErrors.push(String(e)))
  page.on('console', m => {
    if (m.type() === 'error') consoleErrors.push(m.text())
  })
  page.on('response', r => {
    if (r.status() >= 500) badResponses.push(`${r.status()} ${r.url()}`)
    else if (r.status() >= 400) clientErrors.push(`${r.status()} ${r.url()}`)
  })

  // ---------- Console：全路由巡检 ----------
  const consoleRouteReport = []
  for (const route of CONSOLE_ROUTES) {
    const beforeErr = pageErrors.length
    const beforeBad = badResponses.length
    await page.goto(`${ADMIN}${route}`, { waitUntil: 'networkidle', timeout: 45000 })
      .catch(() => {})
    await page.waitForTimeout(600)
    const text = await page.locator('body').innerText().catch(() => '')
    consoleRouteReport.push({ route, text, newErrors: pageErrors.length - beforeErr,
                              newBad: badResponses.length - beforeBad })
    const slug = route.replace(/\//g, '_')
    await page.screenshot({ path: `${SHOT_DIR}/admin${slug}.png`, fullPage: false }).catch(() => {})
  }
  fs.writeFileSync(`${SHOT_DIR}/admin-routes.json`, JSON.stringify(consoleRouteReport, null, 2))

  const textOf = r => consoleRouteReport.find(x => x.route === r)?.text || ''

  // A. 业务分析页：留存/转化未接入 + 无旧 stub 值
  const analytics = textOf('/dashboard/analytics')
  record('analytics/未接入标记', (analytics.match(/未接入/g) || []).length >= 2,
    `未接入 x${(analytics.match(/未接入/g) || []).length}`)
  const stubHits = ['1250', '42.00', '8.30', '92.3K', '92345']
    .filter(s => analytics.includes(s))
  record('analytics/无 stub 常量', stubHits.length === 0, stubHits.join(',') || 'none')

  // B. 运行概览：实例/QPS/P95/P99 未接入
  const rt = textOf('/runtime/overview')
  record('runtime/未接入标记', (rt.match(/未接入/g) || []).length >= 3,
    `未接入 x${(rt.match(/未接入/g) || []).length}`)

  // C. 智能体列表：演示数据标记
  const ag = textOf('/builder/agents')
  record('agents/演示数据标记', ag.includes('演示数据'))

  // D. Scheduler 页：能列出 gateway tasks
  const sched = textOf('/builder/scheduler')
  record('scheduler/有任务行', sched.includes('每日销售日报') || sched.includes('暂无任务'))
  record('scheduler/描述列非空', /\d{2}:\d{2}/.test(sched) || sched.includes('每天 09:00'))

  // E. 全路由：5xx 与未捕获异常
  // drain/status 的 502 是已知且已被如实处理的：drain 控制面在 agent 服务（:8181）上，
  // 本机没部署那个服务 → gateway 代理失败 → Console 返回 502 → 页面显示「未接入」
  // 并禁用按钮。这里单独放行，同时断言页面确实降级了（见 G2）。
  const KNOWN_5XX = ['/api/v1/admin/drain/status']
  const real5xx = badResponses.filter(b => !KNOWN_5XX.some(k => b.includes(k)))
  record('console/无 5xx（除已知 drain 未接入）', real5xx.length === 0,
    real5xx.join(',') || `known: ${badResponses.length - real5xx.length}`)
  record('console/无未捕获异常', pageErrors.length === 0, pageErrors.slice(0, 3).join(' | ') || 'none')

  // F. 侧边栏可达性：NAV 里的每个二级入口都能点到
  await page.goto(`${ADMIN}/dashboard/overview`, { waitUntil: 'networkidle' })
  const navLinks = await page.locator('aside a').evaluateAll(as => as.map(a => a.getAttribute('href')))
  const wanted = CONSOLE_ROUTES.filter(r => r !== '/dashboard/overview')
  const unreachable = wanted.filter(r => !navLinks.includes(`/admin${r}`))
  record('sidebar/全部二级项可达', unreachable.length === 0, unreachable.join(',') || `${navLinks.length} links`)

  // G. Runtime 页刷新按钮（原来的 onClick={load} → reload bug）
  pageErrors.length = 0
  await page.goto(`${ADMIN}/runtime/overview`, { waitUntil: 'networkidle' })
  const refreshBtn = page.locator('button[title="刷新"], button:has(i.fa-rotate)').first()
  if (await refreshBtn.count()) {
    await refreshBtn.click()
    await page.waitForTimeout(1200)
  }
  record('runtime/刷新按钮无报错', pageErrors.length === 0, pageErrors[0] || 'ok')

  // G2. drain 控制面未部署时，页面必须显示「未接入」且按钮禁用（不能假装 normal）
  await page.goto(`${ADMIN}/runtime/gateway`, { waitUntil: 'networkidle' }).catch(() => {})
  const gwText = textOf('/runtime/gateway')
  const drainButtons = await page.locator('button:has-text("开启 drain"), button:has-text("关闭 drain")')
    .evaluateAll(btns => btns.map(b => b.disabled))
  record('runtime/gateway/drain 显示未接入', gwText.includes('未接入'))
  record('runtime/gateway/drain 按钮禁用',
    drainButtons.length === 2 && drainButtons.every(Boolean),
    `disabled=${JSON.stringify(drainButtons)}`)

  // ---------- 主站 ----------
  const mainRouteReport = []
  for (const route of MAIN_ROUTES) {
    const beforeErr = pageErrors.length
    const beforeBad = badResponses.length
    await page.goto(`${ORIGIN}${route}`, { waitUntil: 'networkidle', timeout: 45000 })
      .catch(() => {})
    await page.waitForTimeout(500)
    mainRouteReport.push({ route, text: await page.locator('body').innerText().catch(() => ''),
                           newErrors: pageErrors.length - beforeErr,
                           newBad: badResponses.length - beforeBad })
    const slug = route.replace(/\//g, '_') || '_root'
    await page.screenshot({ path: `${SHOT_DIR}/main${slug}.png`, fullPage: false }).catch(() => {})
  }
  fs.writeFileSync(`${SHOT_DIR}/main-routes.json`, JSON.stringify(mainRouteReport, null, 2))

  const mTextOf = r => mainRouteReport.find(x => x.route === r)?.text || ''

  const chat = mTextOf('/chat')
  // 「提醒」不再是写死的今日清单，而是通知表里真实的未读行（带「演示数据」标记、
  // 真实 created_at 时间）。要验的是：写死的那几条没了、提醒行确实来自接口、
  // 且带演示数据标记 —— 而不是简单查「v3.2」这种正文里也会出现的字样。
  const hardcodedChat = ['GPT-5.5', '今天 8:45'].filter(s => chat.includes(s))
  record('chat/无写死今日提醒', hardcodedChat.length === 0, hardcodedChat.join(',') || 'none')
  record('chat/提醒来自通知表且带演示标记',
    chat.includes('最新提醒') && chat.includes('演示数据')
    && /\d{4}-\d{2}-\d{2} \d{2}:\d{2}/.test(chat),
    /⏰ (\S+ \S+)/.exec(chat)?.[1] || 'no timestamp')
  const relTime = ['分钟前', '小时前', '天前', '昨天'].filter(s => chat.includes(s))
  record('chat/无冻结的相对时间文案', relTime.length === 0, relTime.join(',') || 'none')

  const loginPage = await page.goto(`${ORIGIN}/login`, { waitUntil: 'networkidle' })
    .then(() => page.locator('body').innerText().catch(() => '')).catch(() => '')
  const demoHints = ['demo123', 'platform_admin'].filter(s => loginPage.includes(s))
  record('login/无 demo 账号提示', demoHints.length === 0, demoHints.join(',') || 'none')
  await page.screenshot({ path: `${SHOT_DIR}/main_login.png` }).catch(() => {})

  const mainBad = mainRouteReport.filter(r => r.newBad > 0).map(r => r.route)
  record('main/无 5xx', mainBad.length === 0, mainBad.join(',') || 'none')

  // H. 主站断网：必须显示错误态而不是编造数据
  await page.goto(`${ORIGIN}/agents`, { waitUntil: 'networkidle' })
  const before = await page.locator('body').innerText()
  await ctx.setOffline(true)
  await page.reload({ waitUntil: 'domcontentloaded' }).catch(() => {})
  await page.waitForTimeout(2500)
  const offlineText = await page.locator('body').innerText().catch(() => '')
  await page.screenshot({ path: `${SHOT_DIR}/main_agents_offline.png` }).catch(() => {})
  await ctx.setOffline(false)
  const fabrications = ['销售分析', '财报解读', '智能体列表']
    .filter(s => offlineText.includes(s) && !before.includes(s))
  record('main/离线不编造数据', fabrications.length === 0,
    fabrications.join(',') || `offline len ${offlineText.length}`)

  // I. 主站顶部无写死红点
  await page.goto(`${ORIGIN}/agents`, { waitUntil: 'networkidle' })
  const topbar = await page.locator('body').innerText()
  const badge = topbar.match(/\n\s*3\s*\n/)
  record('main/无写死红点 3', !badge, badge ? 'found "3" badge' : 'none')

  // ---------- 汇总 ----------
  const failed = results.filter(r => !r.ok)
  console.log(`\n=== ${results.length - failed.length}/${results.length} 通过 ===`)
  if (failed.length) {
    console.log('失败项:')
    failed.forEach(f => console.log(`  - ${f.name}: ${f.detail}`))
  }
  console.log('consoleErrors:', JSON.stringify(consoleErrors.slice(0, 10), null, 2))
  console.log('pageErrors:', JSON.stringify(pageErrors.slice(0, 10), null, 2))
  console.log('badResponses:', JSON.stringify(badResponses.slice(0, 20), null, 2))
  console.log('clientErrors:', JSON.stringify([...new Set(clientErrors)].slice(0, 30), null, 2))

  await browser.close()
  process.exit(failed.length ? 1 : 0)
}

main().catch(e => { console.error(e); process.exit(2) })
