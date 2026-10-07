import { useEffect, useState } from 'react'
import { api } from '../../services/api'

const TITLE = '📋 操作日志'
const DESC = '审计日志 — 独立 audit_log 表(append-only),所有写接口自动落地'

const ACTION_ICON = {
  create:  'fa-circle-plus text-emerald-500',
  update:  'fa-pen text-amber-500',
  delete:  'fa-trash text-red-500',
  login:   'fa-right-to-bracket text-sky-500',
  export:  'fa-file-export text-violet-500',
}

const SOURCE_COLOR = {
  api:     'bg-sky-50 text-sky-700 border-sky-100',
  admin:   'bg-violet-50 text-violet-700 border-violet-100',
  console: 'bg-emerald-50 text-emerald-700 border-emerald-100',
  agent:   'bg-amber-50 text-amber-700 border-amber-100',
}

export default function Audit() {
  const [items, setItems] = useState([])
  const [total, setTotal] = useState(0)
  const [loading, setLoading] = useState(true)
  const [error, setError] = useState('')
  const [keyword, setKeyword] = useState('')
  const [actionFilter, setActionFilter] = useState('')
  const [days, setDays] = useState(7)
  const [limit, setLimit] = useState(200)

  async function load() {
    setLoading(true)
    setError('')
    try {
      const qs = new URLSearchParams({ limit: String(limit), days: String(days) })
      if (actionFilter) qs.set('action', actionFilter)
      const r = await api.get(`/api/v1/audit/logs?${qs}`)
      setItems(r.items || [])
      setTotal(r.total || 0)
    } catch (e) {
      setError(String(e.message || e))
    } finally {
      setLoading(false)
    }
  }

  useEffect(() => { load() }, [days, limit, actionFilter])

  const filtered = items.filter(it => {
    if (!keyword) return true
    const k = keyword.toLowerCase()
    return (
      String(it.actor).toLowerCase().includes(k) ||
      String(it.action).toLowerCase().includes(k) ||
      String(it.target).toLowerCase().includes(k) ||
      String(it.ip || '').toLowerCase().includes(k)
    )
  })

  return (
    <div className="max-w-6xl space-y-4">
      <div className="flex items-center justify-between">
        <div>
          <h1 className="text-xl font-bold mb-1">{TITLE}</h1>
          <p className="text-slate-500 text-sm">{DESC}</p>
        </div>
        <button onClick={load}
                className="px-3 py-1.5 text-slate-500 hover:text-brand-500 text-sm border border-slate-200 rounded-lg">
          <i className="fa-solid fa-rotate mr-1" /> 刷新
        </button>
      </div>

      <div className="bg-white rounded-xl border border-slate-200 overflow-hidden">
        <div className="px-5 py-3 border-b border-slate-100 flex items-center gap-3 flex-wrap">
          <div className="flex-1 max-w-sm relative">
            <i className="fa-solid fa-search absolute left-3 top-1/2 -translate-y-1/2 text-slate-400 text-sm" />
            <input type="text" placeholder="搜索 actor / action / target / IP"
                   value={keyword}
                   onChange={e => setKeyword(e.target.value)}
                   className="w-full pl-9 pr-3 py-2 text-sm border border-slate-200 rounded-lg focus:outline-none focus:ring-2 focus:ring-brand-200" />
          </div>
          <select value={actionFilter} onChange={e => setActionFilter(e.target.value)}
                  className="px-2 py-1 text-sm border border-slate-200 rounded-lg">
            <option value="">全部动作</option>
            <option value="create">create</option>
            <option value="update">update</option>
            <option value="delete">delete</option>
            <option value="login">login</option>
            <option value="export">export</option>
          </select>
          <select value={days} onChange={e => setDays(Number(e.target.value))}
                  className="px-2 py-1 text-sm border border-slate-200 rounded-lg">
            <option value={1}>近 24h</option>
            <option value={7}>近 7 天</option>
            <option value={30}>近 30 天</option>
            <option value={90}>近 90 天</option>
          </select>
          <select value={limit} onChange={e => setLimit(Number(e.target.value))}
                  className="px-2 py-1 text-sm border border-slate-200 rounded-lg">
            <option value={50}>50 条</option>
            <option value={200}>200 条</option>
            <option value={500}>500 条</option>
          </select>
          <div className="text-xs text-slate-500">
            共 {total} 条 / 当前 {filtered.length} 条
          </div>
        </div>

        {error ? (
          <div className="px-5 py-8 text-center text-red-600 text-sm">加载失败:{error}</div>
        ) : loading ? (
          <div className="px-5 py-12 text-center text-slate-400 text-sm">加载中…</div>
        ) : (
          <table className="w-full text-sm">
            <thead className="bg-slate-50 text-slate-500 text-xs uppercase">
              <tr>
                <th className="text-left px-5 py-2 font-medium">time</th>
                <th className="text-left px-5 py-2 font-medium">actor</th>
                <th className="text-left px-5 py-2 font-medium">action</th>
                <th className="text-left px-5 py-2 font-medium">target</th>
                <th className="text-left px-5 py-2 font-medium">source</th>
                <th className="text-left px-5 py-2 font-medium">IP</th>
                <th className="text-left px-5 py-2 font-medium">tenant</th>
              </tr>
            </thead>
            <tbody className="divide-y divide-slate-100">
              {filtered.map(e => (
                <tr key={e.id} className="hover:bg-slate-50">
                  <td className="px-5 py-2.5 text-slate-500 text-xs font-mono whitespace-nowrap">
                    {e.at ? new Date(e.at).toLocaleString() : '—'}
                  </td>
                  <td className="px-5 py-2.5 text-slate-700 text-xs font-mono">{e.actor}</td>
                  <td className="px-5 py-2.5 text-xs">
                    <i className={`fa-solid ${ACTION_ICON[e.action] || 'fa-circle text-slate-400'} mr-1`} />
                    <span className="text-slate-700">{e.action}</span>
                  </td>
                  <td className="px-5 py-2.5 text-slate-500 text-xs font-mono truncate max-w-[14rem]" title={String(e.target)}>
                    {e.target}
                  </td>
                  <td className="px-5 py-2.5">
                    <span className={`inline-block px-2 py-0.5 text-xs rounded border ${SOURCE_COLOR[e.source] || 'bg-slate-50 text-slate-700 border-slate-100'}`}>
                      {e.source}
                    </span>
                  </td>
                  <td className="px-5 py-2.5 text-slate-500 text-xs font-mono">{e.ip || '—'}</td>
                  <td className="px-5 py-2.5 text-slate-500 text-xs">{e.tenantId || '—'}</td>
                </tr>
              ))}
              {filtered.length === 0 && (
                <tr><td colSpan="7" className="px-5 py-10 text-center text-slate-400">
                  暂无审计事件 · 触发任意写接口即可生成(create/update/delete)
                </td></tr>
              )}
            </tbody>
          </table>
        )}
      </div>

      <div className="bg-sky-50 border border-sky-200 rounded-lg px-4 py-3 text-sm text-sky-800">
        <i className="fa-solid fa-circle-info mr-2" />
        后端 <code>_AuditMiddleware</code> 自动捕获所有 /api/v1/* 写操作;
        健康检查、internal 上报、导出、自身 audit 接口已加白名单避免噪音。
      </div>
    </div>
  )
}