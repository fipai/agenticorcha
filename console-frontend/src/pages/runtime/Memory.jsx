import { useMemo, useState } from 'react'
import { useApi } from '../../hooks/useApi'
import { Loading } from '../../components/common/Loading'
import { Empty } from '../../components/common/Empty'
import { ErrorState } from '../../components/common/ErrorState'
import { DemoDataChip } from '../../components/common/DemoDataChip'

const TITLE = '🧠 记忆管理'
const DESC = '短期记忆 = 会话列表(gateway DB + LangGraph checkpointer);长期记忆尚未实现'

function Stat({ label, value, icon, color, hint }) {
  const palette = {
    brand:   'bg-brand-50 text-brand-600 border-brand-100',
    emerald: 'bg-emerald-50 text-emerald-600 border-emerald-100',
    sky:     'bg-sky-50 text-sky-600 border-sky-100',
    amber:   'bg-amber-50 text-amber-600 border-amber-100',
  }[color] || 'bg-slate-50 text-slate-600 border-slate-100'
  return (
    <div className="bg-white rounded-xl border border-slate-200 px-5 py-4 flex items-center gap-4">
      <div className={`w-10 h-10 rounded-lg flex items-center justify-center border ${palette}`}>
        <i className={`fa-solid ${icon}`} />
      </div>
      <div>
        <div className="text-2xl font-bold text-slate-800">{value}</div>
        <div className="text-xs text-slate-500">{label}</div>
        {hint && <div className="text-[10px] text-slate-400 mt-0.5">{hint}</div>}
      </div>
    </div>
  )
}

export default function Memory() {
  const { data, loading, error, reload } = useApi('/api/v1/sessions?page=1&pageSize=100')
  const [keyword, setKeyword] = useState('')

  const sessions = Array.isArray(data) ? data : (data?.items || [])
  // total 来自后端(网关返回的全量条数)。没有 total 时不能拿当前页的条数冒充。
  const total = typeof data?.total === 'number' ? data.total : null

  const { active, completed, recent } = useMemo(() => {
    const cutoff = Date.now() - 24 * 3600 * 1000
    return {
      active:    sessions.filter((s) => s.status === 'active' || !s.status).length,
      completed: sessions.filter((s) => s.status === 'completed').length,
      recent:    sessions.filter((s) => {
        const t = s.time || s.last_message_at
        return t && (Date.now() - new Date(t).getTime() < cutoff)
      }).length,
    }
  }, [sessions])

  const filtered = useMemo(() => {
    if (!keyword) return sessions
    const k = keyword.toLowerCase()
    return sessions.filter((s) =>
      (s.title || '').toLowerCase().includes(k)
      || (s.agent || s.agent_name || '').toLowerCase().includes(k)
      || (s.id || '').toLowerCase().includes(k))
  }, [sessions, keyword])

  return (
    <div className="max-w-6xl space-y-4">
      <div className="flex items-center justify-between">
        <div>
          <h1 className="text-xl font-bold mb-1">{TITLE}</h1>
          <p className="text-slate-500 text-sm">{DESC}</p>
        </div>
        <button onClick={reload}
                className="px-3 py-1.5 text-slate-500 hover:text-brand-500 text-sm border border-slate-200 rounded-lg">
          <i className="fa-solid fa-rotate mr-1" /> 刷新
        </button>
      </div>

      <div className="grid grid-cols-4 gap-4">
        <Stat label="总会话" value={total == null ? '—' : total} icon="fa-comments" color="brand"
              hint="网关返回的全量条数" />
        <Stat label="本页活跃" value={active} icon="fa-bolt" color="emerald"
              hint="当前页 status=active" />
        <Stat label="本页已完成" value={completed} icon="fa-circle-check" color="sky"
              hint="当前页 status=completed" />
        <Stat label="本页近 24h" value={recent} icon="fa-clock" color="amber"
              hint="当前页有消息时间" />
      </div>

      <div className="bg-white rounded-xl border border-slate-200 overflow-hidden">
        <div className="px-5 py-3 border-b border-slate-100 flex items-center gap-3">
          <div className="flex-1 max-w-sm relative">
            <i className="fa-solid fa-search absolute left-3 top-1/2 -translate-y-1/2 text-slate-400 text-sm" />
            <input type="text" placeholder="搜索 title / agent / id"
                   value={keyword}
                   onChange={(e) => setKeyword(e.target.value)}
                   className="w-full pl-9 pr-3 py-2 text-sm border border-slate-200 rounded-lg focus:outline-none focus:ring-2 focus:ring-brand-200" />
          </div>
          <div className="text-xs text-slate-500">本页 {filtered.length} 条 / 全量 {total == null ? '—' : total} 条</div>
        </div>

        {error ? (
          <div className="px-5 py-5">
            <ErrorState error={error} onRetry={reload} />
          </div>
        ) : loading ? (
          <Loading className="px-5 py-12" />
        ) : (
          <table className="w-full text-sm">
            <thead className="bg-slate-50 text-slate-500 text-xs uppercase">
              <tr>
                <th className="text-left px-5 py-2 font-medium">session id</th>
                <th className="text-left px-5 py-2 font-medium">title</th>
                <th className="text-left px-5 py-2 font-medium">agent</th>
                <th className="text-left px-5 py-2 font-medium">status</th>
                <th className="text-left px-5 py-2 font-medium">last_message_at</th>
              </tr>
            </thead>
            <tbody className="divide-y divide-slate-100">
              {filtered.map((s) => (
                <tr key={s.id} className="hover:bg-slate-50">
                  <td className="px-5 py-2.5 text-slate-500 text-xs font-mono truncate max-w-[12rem]" title={s.id}>
                    {s.id}
                  </td>
                  <td className="px-5 py-2.5 text-slate-700 max-w-md truncate" title={s.title}>
                    <span className="inline-flex items-center gap-2">
                      {s.title || '—'}
                      {s.dataSource === 'DEMO' && <DemoDataChip />}
                    </span>
                  </td>
                  <td className="px-5 py-2.5 text-slate-600 text-xs">{s.agent || s.agent_name || '—'}</td>
                  <td className="px-5 py-2.5">
                    <span className={`inline-block px-2 py-0.5 text-xs rounded border ${
                      s.status === 'completed'
                        ? 'bg-slate-50 text-slate-500 border-slate-200'
                        : 'bg-emerald-50 text-emerald-700 border-emerald-100'
                    }`}>{s.status || 'active'}</span>
                  </td>
                  <td className="px-5 py-2.5 text-slate-500 text-xs whitespace-nowrap">
                    {s.time || s.last_message_at
                      ? new Date(s.time || s.last_message_at).toLocaleString()
                      : '—'}
                  </td>
                </tr>
              ))}
              {filtered.length === 0 && <Empty label="暂无会话" colSpan={5} />}
            </tbody>
          </table>
        )}
      </div>

      <div className="bg-amber-50 border border-amber-200 rounded-lg px-4 py-3 text-sm text-amber-800">
        <i className="fa-solid fa-circle-info mr-2" />
        短期记忆由 LangGraph checkpointer 保 session,长期记忆(summary / facts)尚未实现;
        消息全文见 <code>/api/v1/sessions/{'{id}'}/messages</code>。
        上面三张「本页」统计只覆盖当前加载的 {sessions.length} 条,不是全量口径。
      </div>
    </div>
  )
}
