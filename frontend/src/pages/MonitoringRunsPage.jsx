import { useEffect, useState } from 'react'
import { listRuntimeLogs } from '../services/monitoringService'
import { Loading, Empty } from '../components/common/Loading'

function MonitoringRunsPage({ alertsOnly = false }) {
  const [logs, setLogs] = useState([])
  const [level, setLevel] = useState(alertsOnly ? 'ERROR' : '')
  const [loading, setLoading] = useState(true)
  const [error, setError] = useState('')

  async function load() {
    setLoading(true); setError('')
    try { const data = await listRuntimeLogs({ hours: 24, level }); setLogs(data.items || data || []) } catch (e) { setError(e.message || '运行记录加载失败') } finally { setLoading(false) }
  }
  useEffect(() => { load() }, [level])

  return <section className="max-w-6xl space-y-5"><div className="flex items-start justify-between"><div><p className="text-xs font-semibold uppercase tracking-[0.16em] text-brand-600">执行监控</p><h1 className="mt-1 text-2xl font-semibold text-ink-900">{alertsOnly ? '异常与告警' : '运行记录'}</h1><p className="mt-2 text-sm text-slate-500">{alertsOnly ? '集中查看任务执行失败、调用异常和需要处理的运行事件。' : '查看最近 24 小时的执行日志和调用链入口。'}</p></div><button onClick={load} className="rounded-lg border border-slate-200 px-3 py-2 text-sm text-slate-500 hover:bg-white"><i className="fas fa-rotate mr-1" />刷新</button></div><div className="flex items-center gap-3 rounded-xl border border-slate-200 bg-white p-4"><label className="text-sm text-slate-500">级别</label><select value={level} onChange={(e) => setLevel(e.target.value)} className="rounded-lg border border-slate-200 px-3 py-2 text-sm"><option value="">全部</option><option value="WARNING">WARNING</option><option value="ERROR">ERROR</option><option value="CRITICAL">CRITICAL</option></select><span className="ml-auto text-xs text-slate-400">最近 24 小时</span></div>{error && <div className="rounded-lg border border-red-100 bg-red-50 px-4 py-3 text-sm text-red-700">{error}</div>}{loading ? <Loading text="加载运行记录..." /> : logs.length === 0 ? <Empty text={alertsOnly ? '暂无异常告警' : '暂无运行记录'} /> : <div className="overflow-hidden rounded-xl border border-slate-200 bg-white"><table className="w-full text-left text-sm"><thead className="bg-slate-50 text-xs text-slate-500"><tr><th className="px-5 py-3 font-medium">时间</th><th className="px-5 py-3 font-medium">级别</th><th className="px-5 py-3 font-medium">Agent</th><th className="px-5 py-3 font-medium">技能</th><th className="px-5 py-3 font-medium">消息</th></tr></thead><tbody className="divide-y divide-slate-100">{logs.map((log) => <tr key={log.id || `${log.timestamp}-${log.message}`} className="hover:bg-slate-50"><td className="whitespace-nowrap px-5 py-3 text-xs text-slate-500">{log.timestamp ? new Date(log.timestamp).toLocaleString() : '—'}</td><td className="px-5 py-3"><span className={`rounded-full px-2 py-1 text-xs ${['ERROR', 'CRITICAL'].includes(log.level) ? 'bg-red-50 text-red-700' : log.level === 'WARNING' ? 'bg-amber-50 text-amber-700' : 'bg-slate-100 text-slate-600'}`}>{log.level || 'INFO'}</span></td><td className="px-5 py-3 text-xs text-slate-500">{log.agentId || '—'}</td><td className="px-5 py-3 text-xs text-slate-500">{log.skillId || '—'}</td><td className="max-w-xl truncate px-5 py-3 text-slate-700" title={log.message}>{log.message || '—'}</td></tr>)}</tbody></table></div>}</section>
}

export default MonitoringRunsPage
