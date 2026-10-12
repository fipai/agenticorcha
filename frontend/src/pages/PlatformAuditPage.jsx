import { useEffect, useState } from 'react'
import { listAuditLogs } from '../services/platformService'
import { Loading, Empty } from '../components/common/Loading'

const fallbackLogs = [
  { id: 'demo-audit-1', timestamp: '2026-10-12T09:20:00Z', actorName: '张三', action: '发布智能体', resource: '销售分析助手', resourceId: 'agent-sales', tenantId: 'demo-tenant' },
  { id: 'demo-audit-2', timestamp: '2026-10-12T09:05:00Z', actorName: '系统', action: '执行任务', resource: '每日销售日报', resourceId: 'task-sales', tenantId: 'demo-tenant' },
  { id: 'demo-audit-3', timestamp: '2026-10-11T17:42:00Z', actorName: '李四', action: '修改工作流', resource: '业务交付审核流程', resourceId: 'workflow-review', tenantId: 'demo-tenant' },
]

function PlatformAuditPage() {
  const [logs, setLogs] = useState([])
  const [action, setAction] = useState('')
  const [loading, setLoading] = useState(true)
  const [error, setError] = useState('')
  const [demo, setDemo] = useState(false)

  async function load() {
    setLoading(true); setError(''); setDemo(false)
    try { const data = await listAuditLogs({ action }); setLogs(Array.isArray(data) ? data : data.items || []) } catch (e) { setLogs(fallbackLogs); setDemo(true) } finally { setLoading(false) }
  }
  useEffect(() => { load() }, [action])

  return <section className="max-w-6xl space-y-5"><div className="flex flex-wrap items-start justify-between gap-4"><div><p className="text-xs font-semibold uppercase tracking-[0.16em] text-brand-600">平台管理</p><h1 className="mt-1 text-2xl font-semibold text-ink-900">业务审计</h1><p className="mt-2 text-sm text-slate-500">记录任务、智能体、工作流和业务交付物的关键操作；账户与权限由 07Account 统一管理。</p></div><button onClick={load} className="rounded-lg border border-slate-200 px-3 py-2 text-sm text-slate-500 hover:bg-white"><i className="fas fa-rotate mr-1" />刷新</button></div>{demo && <div className="rounded-lg border border-brand-100 bg-brand-50 px-4 py-3 text-sm text-brand-700">当前展示本地示例审计记录，连接控制面后将自动替换为真实数据。</div>}<div className="flex flex-wrap items-center gap-3 rounded-xl border border-slate-200 bg-white p-4"><label className="text-sm text-slate-500">操作类型</label><select value={action} onChange={(e) => setAction(e.target.value)} className="rounded-lg border border-slate-200 px-3 py-2 text-sm"><option value="">全部操作</option><option value="create">创建</option><option value="update">修改</option><option value="publish">发布</option><option value="run">执行</option></select><span className="ml-auto text-xs text-slate-400">仅管理员和所有者可查看</span></div>{error && <div className="rounded-lg border border-red-100 bg-red-50 px-4 py-3 text-sm text-red-700">{error}</div>}{loading ? <Loading text="加载审计记录..." /> : logs.length === 0 ? <Empty text="暂无审计记录" /> : <div className="overflow-hidden rounded-xl border border-slate-200 bg-white"><table className="w-full text-left text-sm"><thead className="bg-slate-50 text-xs text-slate-500"><tr><th className="px-5 py-3 font-medium">时间</th><th className="px-5 py-3 font-medium">操作者</th><th className="px-5 py-3 font-medium">操作</th><th className="px-5 py-3 font-medium">业务资源</th><th className="px-5 py-3 font-medium">租户</th></tr></thead><tbody className="divide-y divide-slate-100">{logs.map((log) => <tr key={log.id} className="hover:bg-slate-50"><td className="whitespace-nowrap px-5 py-4 text-xs text-slate-500">{log.timestamp ? new Date(log.timestamp).toLocaleString() : '—'}</td><td className="px-5 py-4 font-medium text-slate-700">{log.actorName || log.actorId || '系统'}</td><td className="px-5 py-4"><span className="rounded-full bg-slate-100 px-2 py-1 text-xs text-slate-600">{log.action || '—'}</span></td><td className="px-5 py-4 text-slate-600">{log.resource || '—'}<span className="ml-2 text-xs text-slate-400">{log.resourceId || ''}</span></td><td className="px-5 py-4 text-xs text-slate-500">{log.tenantId || '—'}</td></tr>)}</tbody></table></div>}</section>
}

export default PlatformAuditPage
