import { useState, useMemo } from 'react'
import { useApi } from '../../hooks/useApi'
import { Loading } from '../../components/common/Loading'
import { ErrorState } from '../../components/common/ErrorState'

const TITLE = '📋 操作日志'
const DESC = '审计日志 — 独立 audit_logs 表(append-only),Console 的 /api/v1/** 写操作由后端拦截器自动落地'

const ACTION_ICON = {
  create:  'fa-circle-plus text-emerald-500',
  update:  'fa-pen text-amber-500',
  delete:  'fa-trash text-red-500',
  export:  'fa-file-export text-violet-500',
}

const OUTCOME_STYLE = {
  success: 'bg-emerald-50 text-emerald-700 border-emerald-100',
  failure: 'bg-red-50 text-red-700 border-red-100',
}

export default function Audit() {
  const [keyword, setKeyword] = useState('')
  const [actionFilter, setActionFilter] = useState('')
  const [days, setDays] = useState(7)
  const [pageSize, setPageSize] = useState(50)

  const path = useMemo(() => {
    const from = new Date(Date.now() - days * 86400000).toISOString()
    const qs = new URLSearchParams({ page: '1', pageSize: String(pageSize), from })
    if (actionFilter) qs.set('action', actionFilter)
    return `/api/v1/audit/logs?${qs}`
  }, [days, pageSize, actionFilter])

  const { data, loading, error, reload } = useApi(path, [path])
  // 动作下拉的选项来自后端实际记录过的动作 —— 表里没有的动作不会出现，
  // 也不会出现"点了没反应"的假选项。
  const { data: actionData } = useApi('/api/v1/audit/logs/actions')
  const actions = Array.isArray(actionData) ? actionData : []

  const items = data?.items || []
  const total = data?.total || 0

  function load() { reload() }

  const filtered = items.filter(it => {
    if (!keyword) return true
    const k = keyword.toLowerCase()
    return (
      String(it.actorId || '').toLowerCase().includes(k) ||
      String(it.actorName || '').toLowerCase().includes(k) ||
      String(it.action || '').toLowerCase().includes(k) ||
      String(it.resource || '').toLowerCase().includes(k) ||
      String(it.resourceId || '').toLowerCase().includes(k) ||
      String(it.ipAddress || '').toLowerCase().includes(k)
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
            <input type="text" placeholder="搜索 actor / action / resource / IP"
                   value={keyword}
                   onChange={e => setKeyword(e.target.value)}
                   className="w-full pl-9 pr-3 py-2 text-sm border border-slate-200 rounded-lg focus:outline-none focus:ring-2 focus:ring-brand-200" />
          </div>
          <select value={actionFilter} onChange={e => setActionFilter(e.target.value)}
                  className="px-2 py-1 text-sm border border-slate-200 rounded-lg">
            <option value="">全部动作</option>
            {actions.map(a => <option key={a} value={a}>{a}</option>)}
          </select>
          <select value={days} onChange={e => setDays(Number(e.target.value))}
                  className="px-2 py-1 text-sm border border-slate-200 rounded-lg">
            <option value={1}>近 24h</option>
            <option value={7}>近 7 天</option>
            <option value={30}>近 30 天</option>
            <option value={90}>近 90 天</option>
          </select>
          <select value={pageSize} onChange={e => setPageSize(Number(e.target.value))}
                  className="px-2 py-1 text-sm border border-slate-200 rounded-lg">
            <option value={20}>20 条</option>
            <option value={50}>50 条</option>
            <option value={100}>100 条</option>
          </select>
          <div className="text-xs text-slate-500">
            共 {total} 条 / 当前 {filtered.length} 条
          </div>
        </div>

        {error ? (
          <div className="px-5 py-4"><ErrorState error={`加载失败:${error}`} onRetry={reload} /></div>
        ) : loading ? (
          <Loading className="px-5 py-12" />
        ) : (
          <table className="w-full text-sm">
            <thead className="bg-slate-50 text-slate-500 text-xs uppercase">
              <tr>
                <th className="text-left px-5 py-2 font-medium">time</th>
                <th className="text-left px-5 py-2 font-medium">actor</th>
                <th className="text-left px-5 py-2 font-medium">action</th>
                <th className="text-left px-5 py-2 font-medium">result</th>
                <th className="text-left px-5 py-2 font-medium">resource</th>
                <th className="text-left px-5 py-2 font-medium">target</th>
                <th className="text-left px-5 py-2 font-medium">IP</th>
                <th className="text-left px-5 py-2 font-medium">tenant</th>
              </tr>
            </thead>
            <tbody className="divide-y divide-slate-100">
              {filtered.map(e => (
                <tr key={e.id} className="hover:bg-slate-50">
                  <td className="px-5 py-2.5 text-slate-500 text-xs font-mono whitespace-nowrap">
                    {e.timestamp ? new Date(e.timestamp).toLocaleString() : '—'}
                  </td>
                  <td className="px-5 py-2.5 text-slate-700 text-xs font-mono">
                    {e.actorName || e.actorId || '—'}
                  </td>
                  <td className="px-5 py-2.5 text-xs">
                    <i className={`fa-solid ${ACTION_ICON[e.action] || 'fa-circle text-slate-400'} mr-1`} />
                    <span className="text-slate-700">{e.action}</span>
                  </td>
                  <td className="px-5 py-2.5">
                    <span className={`inline-block px-2 py-0.5 text-xs rounded border ${OUTCOME_STYLE[e.outcome] || 'bg-slate-50 text-slate-700 border-slate-100'}`}>
                      {e.outcome || '—'}
                    </span>
                  </td>
                  <td className="px-5 py-2.5 text-slate-500 text-xs font-mono truncate max-w-[14rem]" title={String(e.resource || '')}>
                    {e.resource || '—'}
                  </td>
                  <td className="px-5 py-2.5 text-slate-500 text-xs font-mono truncate max-w-[10rem]" title={String(e.resourceId || '')}>
                    {e.resourceId || '—'}
                  </td>
                  <td className="px-5 py-2.5 text-slate-500 text-xs font-mono">{e.ipAddress || '—'}</td>
                  <td className="px-5 py-2.5 text-slate-500 text-xs">{e.tenantId || '—'}</td>
                </tr>
              ))}
              {filtered.length === 0 && (
                <tr><td colSpan="8" className="px-5 py-10 text-center text-slate-400">
                  {total === 0
                    ? '暂无审计事件 — Console 里执行任意写操作(创建/修改/删除/导出)后会出现在这里'
                    : '当前页无匹配记录'}
                </td></tr>
              )}
            </tbody>
          </table>
        )}
      </div>

      <div className="bg-sky-50 border border-sky-200 rounded-lg px-4 py-3 text-sm text-sky-800">
        <i className="fa-solid fa-circle-info mr-2" />
        后端 <code>AuditWriteInterceptor</code> 在响应结束后把 <code>/api/v1/**</code> 的写操作
        落进 <code>audit_logs</code>(操作者 / 动作 / 资源 / 目标 ID / IP / 结果);只读接口不记录。
      </div>
    </div>
  )
}
