import { useEffect, useState } from 'react'
import { createRuntimeVersion, listRuntimeVersions, rollbackRuntimeVersion } from '../services/monitoringService'
import { listManagedAgents } from '../services/capabilityService'
import { Loading, Empty } from '../components/common/Loading'

const fallbackVersions = [
  { id: 'demo-v32', agentId: 'sales-analysis', version: 'v3.2', compatibility: 'compatible', active: true, releasedAt: '2026-10-08T09:00:00Z', author: '系统' },
  { id: 'demo-v31', agentId: 'sales-analysis', version: 'v3.1', compatibility: 'compatible', active: false, releasedAt: '2026-09-20T09:00:00Z', author: '张三' },
  { id: 'demo-v18', agentId: 'customer-service', version: 'v1.8', compatibility: 'deprecated', active: true, releasedAt: '2026-10-06T15:30:00Z', author: '李四' },
]

function MonitoringVersionsPage() {
  const [versions, setVersions] = useState([])
  const [agents, setAgents] = useState([])
  const [loading, setLoading] = useState(true)
  const [saving, setSaving] = useState(false)
  const [error, setError] = useState('')
  const [notice, setNotice] = useState('')
  const [form, setForm] = useState({ agentId: '', version: '', compatibility: 'compatible', active: false })

  async function load() {
    setLoading(true); setError('')
    try { const [versionData, agentData] = await Promise.all([listRuntimeVersions(), listManagedAgents()]); setVersions(Array.isArray(versionData) ? versionData : versionData.items || []); setAgents(agentData) } catch (e) { setVersions(fallbackVersions); setNotice('当前展示本地示例版本，连接运行时后可管理真实发布记录。'); try { setAgents(await listManagedAgents()) } catch {} } finally { setLoading(false) }
  }
  useEffect(() => { load() }, [])

  async function submit(event) {
    event.preventDefault()
    if (!form.agentId.trim() || !form.version.trim()) { setError('请填写 Agent 标识和版本号'); return }
    setSaving(true); setError(''); setNotice('')
    try { const created = await createRuntimeVersion({ ...form, agentId: form.agentId.trim(), version: form.version.trim() }); setVersions((current) => [created, ...current]); setForm({ agentId: '', version: '', compatibility: 'compatible', active: false }); setNotice('版本记录已创建。') } catch (e) { setError(e.message || '版本发布失败，当前账号可能没有发布权限。') } finally { setSaving(false) }
  }

  async function rollback(version) {
    if (!window.confirm(`确认将 ${version.agentId} 回滚到 ${version.version}？`)) return
    setError(''); setNotice('')
    try { const updated = await rollbackRuntimeVersion(version.id); setVersions((current) => current.map((item) => item.agentId === updated.agentId ? { ...item, active: item.id === updated.id } : item)); setNotice(`已将 ${updated.agentId} 的活动版本切换为 ${updated.version}。运行时热加载将在后续版本接入。`) } catch (e) { setError(e.message || '版本回滚失败') }
  }

  return <section className="max-w-6xl space-y-5"><div className="flex flex-wrap items-start justify-between gap-4"><div><p className="text-xs font-semibold uppercase tracking-[0.16em] text-brand-600">执行监控</p><h1 className="mt-1 text-2xl font-semibold text-ink-900">版本与发布</h1><p className="mt-2 text-sm text-slate-500">管理 Agent 运行版本、兼容性和当前活动版本。</p></div><button onClick={load} className="rounded-lg border border-slate-200 px-3 py-2 text-sm text-slate-500 hover:bg-white"><i className="fas fa-rotate mr-1" />刷新</button></div>{notice && <div className="rounded-lg border border-brand-100 bg-brand-50 px-4 py-3 text-sm text-brand-700">{notice}</div>}{error && <div className="rounded-lg border border-red-100 bg-red-50 px-4 py-3 text-sm text-red-700">{error}</div>}<form onSubmit={submit} className="grid gap-3 rounded-xl border border-brand-100 bg-brand-50/50 p-4 md:grid-cols-[1.3fr_1fr_1fr_auto_auto]"><input list="agent-options" value={form.agentId} onChange={(e) => setForm({ ...form, agentId: e.target.value })} placeholder="Agent 标识" className="rounded-lg border border-slate-200 bg-white px-3 py-2 text-sm" /><datalist id="agent-options">{agents.map((agent) => <option key={agent.id || agent.agentId} value={agent.id || agent.agentId}>{agent.name}</option>)}</datalist><input value={form.version} onChange={(e) => setForm({ ...form, version: e.target.value })} placeholder="版本号，例如 v3.3" className="rounded-lg border border-slate-200 bg-white px-3 py-2 text-sm" /><select value={form.compatibility} onChange={(e) => setForm({ ...form, compatibility: e.target.value })} className="rounded-lg border border-slate-200 bg-white px-3 py-2 text-sm"><option value="compatible">兼容</option><option value="breaking">不兼容变更</option><option value="deprecated">已废弃</option></select><label className="flex items-center gap-2 px-1 text-sm text-slate-600"><input type="checkbox" checked={form.active} onChange={(e) => setForm({ ...form, active: e.target.checked })} />立即启用</label><button disabled={saving} className="rounded-lg bg-slate-900 px-4 py-2 text-sm font-medium text-white disabled:bg-slate-300">{saving ? '发布中…' : '创建版本'}</button></form>{loading ? <Loading text="加载版本记录..." /> : versions.length === 0 ? <Empty text="暂无版本记录" /> : <div className="overflow-hidden rounded-xl border border-slate-200 bg-white"><table className="w-full text-left text-sm"><thead className="bg-slate-50 text-xs text-slate-500"><tr><th className="px-5 py-3 font-medium">Agent</th><th className="px-5 py-3 font-medium">版本</th><th className="px-5 py-3 font-medium">兼容性</th><th className="px-5 py-3 font-medium">发布时间</th><th className="px-5 py-3 font-medium">发布人</th><th className="px-5 py-3 font-medium">状态</th><th className="px-5 py-3 text-right font-medium">操作</th></tr></thead><tbody className="divide-y divide-slate-100">{versions.map((version) => <tr key={version.id} className="hover:bg-slate-50"><td className="px-5 py-4 font-medium text-slate-700">{version.agentId}</td><td className="px-5 py-4 font-mono text-slate-600">{version.version}</td><td className="px-5 py-4"><span className={`rounded-full px-2 py-1 text-xs ${version.compatibility === 'breaking' ? 'bg-red-50 text-red-700' : version.compatibility === 'deprecated' ? 'bg-amber-50 text-amber-700' : 'bg-emerald-50 text-emerald-700'}`}>{version.compatibility === 'breaking' ? '不兼容' : version.compatibility === 'deprecated' ? '已废弃' : '兼容'}</span></td><td className="px-5 py-4 text-xs text-slate-500">{version.releasedAt ? new Date(version.releasedAt).toLocaleString() : '—'}</td><td className="px-5 py-4 text-xs text-slate-500">{version.author || '—'}</td><td className="px-5 py-4">{version.active ? <span className="rounded-full bg-brand-50 px-2 py-1 text-xs text-brand-700">活动版本</span> : <span className="text-xs text-slate-400">历史版本</span>}</td><td className="px-5 py-4 text-right">{!version.active && !version.id?.startsWith('demo-') && <button onClick={() => rollback(version)} className="text-sm font-medium text-brand-600 hover:text-brand-700">回滚</button>}</td></tr>)}</tbody></table></div>}</section>
}

export default MonitoringVersionsPage
