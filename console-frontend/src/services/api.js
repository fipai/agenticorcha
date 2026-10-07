/**
 * Console API 客户端 — 与主前端 services/apiService.js 对齐模式,但更精简.
 * Console 不需要 SSE / chat 类接口,只用普通 JSON CRUD.
 *
 * Cookie SSO: 浏览器自动带 fip_access_token (Domain=.fipai.cn),Java
 * JwtAuthFilter 解析后填 SecurityContext. 前端不读 cookie, 不拼 Authorization.
 *
 * prod BASE 必须是 '/admin' — console SPA 跟 orcha SPA 共享 orcha.fipai.cn 同源,
 * nginx 把 /api/* 转到 orcha gateway (:9998), /admin/api/* 才转到 Java console
 * (:8088). 不加 /admin 前缀的话 fetchMe 会 hit orcha 的 /api/v1/me — 那个
 * endpoint 返回的 me schema 没 authenticated 字段, RequireAuth 误判未登录跳走。
 */

const BASE = import.meta.env.DEV ? '' : '/admin'

async function request(method, path, body) {
  const opts = {
    method,
    credentials: 'include',
    headers: { 'Content-Type': 'application/json' },
  }
  if (body !== undefined) opts.body = JSON.stringify(body)
  const res = await fetch(BASE + path, opts)
  const ct = res.headers.get('content-type') || ''
  if (res.status === 401) {
    // 未登录 → 跳 home 登录。保留当前完整 URL (origin + pathname + search + hash),
    // 否则 home 端收不到 origin,无法跳回 orcha.fipai.cn (实测: datacognis 通,
    // orcha 不通就是因为缺 origin)。不要硬编码 /admin/,否则从 /admin/dashboard/overview
    // 跳走会丢子路径。
    const ret = encodeURIComponent(
      window.location.origin + window.location.pathname + window.location.search + window.location.hash,
    )
    window.location.href = 'https://home.fipai.cn/login?redirect=' + ret
    throw new Error('unauthorized')
  }
  if (!res.ok) {
    let detail = ''
    try {
      const j = await res.json()
      detail = j.errorMessage || j.message || ''
    } catch (_) {}
    throw new Error(detail || `HTTP ${res.status}`)
  }
  if (ct.includes('application/json')) return res.json()
  return res.text()
}

export const api = {
  get:    (path)       => request('GET',    path),
  post:   (path, body) => request('POST',   path, body),
  put:    (path, body) => request('PUT',    path, body),
  del:    (path)       => request('DELETE', path),
  // 分页: 兼容 page/pageSize 返回 items[] 或裸数组
  list: async (path) => {
    const sep = path.includes('?') ? '&' : '?'
    const r = await request('GET', `${path}${sep}page=1&pageSize=50`)
    return Array.isArray(r) ? r : (r.items || [])
  },
  // 原生 fetch — 用于导出 (blob / stream) 这类不走 JSON 的请求
  getRaw: async (path) => {
    const res = await fetch(BASE + path, {
      method: 'GET',
      credentials: 'include',
    })
    if (res.status === 401) {
      const ret = encodeURIComponent(
        window.location.origin + window.location.pathname + window.location.search + window.location.hash,
      )
      window.location.href = 'https://home.fipai.cn/login?redirect=' + ret
      throw new Error('unauthorized')
    }
    if (!res.ok) {
      let detail = ''
      try {
        const t = await res.text()
        detail = t || ''
      } catch (_) {}
      throw new Error(detail || `HTTP ${res.status}`)
    }
    return res
  },
}

/**
 * 取当前用户身份 — 与 ops / cognis / orcha / Console 4 个产品同一行为契约.
 * 401 → 跳 home.fipai.cn/login?redirect=<current>.
 */
export async function fetchMe() {
  const me = await api.get('/api/v1/me')
  return me && me.authenticated ? me : null
}
