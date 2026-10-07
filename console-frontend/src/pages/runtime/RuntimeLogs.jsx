import { useEffect, useState } from 'react'
import { api } from '../../services/api'

const TITLE = '📋 运行记录'
const DESC = '所有执行记录 — 来自 runtime_logs 表,支持按 level / agentId 过滤'

const LEVEL_MAP = {
  DEBUG:    'bg-slate-50 text-slate-500 border-slate-200',
  INFO:     'bg-sky-50 text-sky-700 border-sky-100',
  WARNING:  'bg-amber-50 text-amber-700 border-amber-100',
  ERROR:    'bg-red-50 text-red-700 border-red-100',
  CRITICAL: 'bg-red-100 text-red-800 border-red-200',
}

function LevelBadge({ level }) {
  const cls = LEVEL_MAP[level] || LEVEL_MAP.INFO
  return <span className={`inline-block px-2 py-0.5 text-xs rounded border ${cls}`}>{level || 'UNKNOWN'}</span>
}

function isoMinusHours(h) {
  return new Date(Date.now() - h * 3600 * 1000).toISOString()
}

export default function RuntimeLogs() {
  const [data, setData] = useState({ items: [], total: 0 })
  const [loading, setLoading] = useState(true)
  const [error, setError] = useState('')
  const [hours, setHours] = useState(1)
  const [level, setLevel] = useState('')
  const [agentId, setAgentId] = useState('')
  const [expanded, setExpanded] = useState(null)

  async function load() {
    setLoading(true)
    setError('')
    try {
      const params = new URLSearchParams()
      params.set('from', isoMinusHours(hours))
      params.set('to', new Date().toISOString())
      if (level) params.set('level', level)
      if (agentId.trim()) params.set('agentId', agentId.trim())
      params.set('page', '1')
      params.set('pageSize', '50')
      const r = await api.get(`/api/v1/runtime/logs?${params.toString()}`)
      setData(r || { items: [], total: 0 })
    } catch (e) {
      setError(String(e.message || e))
    } finally {
      setLoading(false)
    }
  }

  useEffect(() => { load() }, [hours, level, agentId])

  return (
    <div className="max-w-6xl space-y-4">
      <div className="flex items-center justify-between">
        <div>
          <h1 className="text-xl font-bold mb-1">{TITLE}</h1>
          <p className="text-slate-500 text-sm">{DESC}</p>
        </div>
        <button onClick={load} title="刷新"
                className="px-3 py-1.5 text-slate-500 hover:text-brand-500 text-sm border border-slate-200 rounded-lg">
          <i className="fa-solid fa-rotate mr-1" /> 刷新
        </button>
      </div>

      <div className="bg-white rounded-xl border border-slate-200 px-4 py-3 flex items-center gap-3 flex-wrap">
        <label className="text-xs text-slate-500">时间窗</label>
        <select value={hours} onChange={e => setHours(Number(e.target.value))}
                className="px-2 py-1 text-sm border border-slate-200 rounded-lg">
          <option value={1}>近 1 小时</option>
          <option value={6}>近 6 小时</option>
          <option value={24}>近 24 小时</option>
          <option value={168}>近 7 天</option>
        </select>
        <label className="text-xs text-slate-500 ml-2">level</label>
        <select value={level} onChange={e => setLevel(e.target.value)}
                className="px-2 py-1 text-sm border border-slate-200 rounded-lg">
          <option value="">全部</option>
          <option value="DEBUG">DEBUG</option>
          <option value="INFO">INFO</option>
          <option value="WARNING">WARNING</option>
          <option value="ERROR">ERROR</option>
          <option value="CRITICAL">CRITICAL</option>
        </select>
        <label className="text-xs text-slate-500 ml-2">agentId</label>
        <input type="text" value={agentId} onChange={e => setAgentId(e.target.value)}
               placeholder="例如:1"
               className="px-2 py-1 text-sm font-mono border border-slate-200 rounded-lg w-24" />
        <div className="ml-auto text-xs text-slate-500">共 {data.total ?? 0} 条</div>
      </div>

      <div className="bg-white rounded-xl border border-slate-200 overflow-hidden">
        {error ? (
          <div className="px-5 py-8 text-center text-red-600 text-sm">加载失败:{error}</div>
        ) : loading ? (
          <div className="px-5 py-12 text-center text-slate-400 text-sm">加载中…</div>
        ) : (
          <table className="w-full text-sm">
            <thead className="bg-slate-50 text-slate-500 text-xs uppercase">
              <tr>
                <th className="text-left px-5 py-2 font-medium">timestamp</th>
                <th className="text-left px-5 py-2 font-medium">level</th>
                <th className="text-left px-5 py-2 font-medium">agent</th>
                <th className="text-left px-5 py-2 font-medium">skill</th>
                <th className="text-left px-5 py-2 font-medium">message</th>
              </tr>
            </thead>
            <tbody className="divide-y divide-slate-100">
              {(data.items || []).map(log => {
                const isOpen = expanded === log.id
                return (
                  <>
                    <tr key={log.id}
                        onClick={() => setExpanded(isOpen ? null : log.id)}
                        className="hover:bg-slate-50 cursor-pointer">
                      <td className="px-5 py-2.5 text-slate-500 text-xs font-mono">
                        {log.timestamp ? new Date(log.timestamp).toLocaleTimeString() : '—'}
                      </td>
                      <td className="px-5 py-2.5"><LevelBadge level={log.level} /></td>
                      <td className="px-5 py-2.5 text-slate-500 text-xs font-mono">{log.agentId || '—'}</td>
                      <td className="px-5 py-2.5 text-slate-500 text-xs font-mono">{log.skillId || '—'}</td>
                      <td className="px-5 py-2.5 text-slate-700 max-w-md truncate" title={log.message}>
                        {log.message || '—'}
                      </td>
                    </tr>
                    {isOpen && (
                      <tr key={log.id + '-detail'} className="bg-slate-50">
                        <td colSpan="5" className="px-5 py-3">
                          <div className="text-xs text-slate-500 space-y-1">
                            <div><b>id:</b> <span className="font-mono">{log.id}</span></div>
                            <div><b>tenant:</b> {log.tenantId || '—'}</div>
                            <div><b>timestamp:</b> {log.timestamp || '—'}</div>
                            <div><b>message:</b> {log.message || '—'}</div>
                            {log.stackTrace && (
                              <pre className="bg-slate-900 text-slate-100 p-3 rounded mt-2 overflow-x-auto text-[11px]">
                                {log.stackTrace}
                              </pre>
                            )}
                            {log.context && Object.keys(log.context).length > 0 && (
                              <details className="mt-2">
                                <summary className="cursor-pointer text-slate-600">context ({(Object.keys(log.context)).length} keys)</summary>
                                <pre className="bg-slate-100 p-2 rounded mt-1 text-[11px] overflow-x-auto">
                                  {JSON.stringify(log.context, null, 2)}
                                </pre>
                              </details>
                            )}
                          </div>
                        </td>
                      </tr>
                    )}
                  </>
                )
              })}
              {(data.items || []).length === 0 && (
                <tr><td colSpan="5" className="px-5 py-10 text-center text-slate-400">该时间窗内无日志</td></tr>
              )}
            </tbody>
          </table>
        )}
      </div>

      <div className="text-xs text-slate-400 px-1">
        数据源:Console Backend <code>runtime_logs</code> PG 表 (V3 migration)。
      </div>
    </div>
  )
}