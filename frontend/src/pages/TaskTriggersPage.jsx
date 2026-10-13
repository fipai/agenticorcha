import { useEffect, useState } from 'react'
import { Link } from 'react-router-dom'
import { listManagedAgents, request } from '../services/capabilityService'
import { Loading, Empty } from '../components/common/Loading'

const demoTriggers = [
  { id: 'demo-1', name: '每日销售日报', type: 'SCHEDULED', schedule: '每天 09:00', target: '销售分析助手', enabled: true },
  { id: 'demo-2', name: '客服工单进入', type: 'WEBHOOK', schedule: '/webhook/ticket', target: '客服助手', enabled: true },
  { id: 'demo-3', name: '库存低于阈值', type: 'EVENT', schedule: 'inventory.threshold.low', target: '运维助手', enabled: false },
]

const labels = { SCHEDULED: '定时', CRON: '定时', WEBHOOK: 'Webhook', EVENT: '事件' }
const demoAgents = [
  { id: 'demo-sales-agent', name: '销售分析助手' },
  { id: 'demo-service-agent', name: '客服助手' },
  { id: 'demo-ops-agent', name: '运维助手' },
]

function TaskTriggersPage() {
  const [triggers, setTriggers] = useState([])
  const [loading, setLoading] = useState(true)
  const [demo, setDemo] = useState(false)
  const [showForm, setShowForm] = useState(false)
  const [agents, setAgents] = useState([])
  const [form, setForm] = useState({ name: '', type: 'SCHEDULED', schedule: '', agentId: '' })
  const [removing, setRemoving] = useState('')
  const [error, setError] = useState('')

  async function load() {
    setLoading(true)
    try {
      const response = await request('/api/v1/triggers?page=1&pageSize=50')
      setTriggers(Array.isArray(response) ? response : response.items || [])
      setDemo(false)
    } catch {
      setTriggers(demoTriggers)
      setDemo(true)
    } finally { setLoading(false) }
  }
  useEffect(() => { load() }, [])
  useEffect(() => { listManagedAgents().then(setAgents).catch(() => setAgents(demoAgents)) }, [])

  async function create(event) {
    event.preventDefault()
    if (!form.name.trim() || !form.schedule.trim() || !form.agentId) return
    try {
      await request('/api/v1/triggers', { method: 'POST', body: JSON.stringify({ name: form.name.trim(), type: form.type, schedule: form.schedule.trim(), agentId: form.agentId }) })
      setShowForm(false); setForm({ name: '', type: 'SCHEDULED', schedule: '', agentId: '' }); await load()
    } catch {
      setTriggers((items) => [{ id: `local-${Date.now()}`, ...form, name: form.name.trim(), enabled: true }, ...items])
      setDemo(true); setShowForm(false); setForm({ name: '', type: 'SCHEDULED', schedule: '', agentId: '' })
    }
  }

  async function removeTrigger(trigger) {
    if (!window.confirm(`确定删除触发规则“${trigger.name}”吗？`)) return
    setRemoving(trigger.id); setError('')
    try {
      await request(`/api/v1/triggers/${encodeURIComponent(trigger.id)}`, { method: 'DELETE' })
      setTriggers((items) => items.filter((item) => item.id !== trigger.id))
    } catch (requestError) {
      if (String(trigger.id).startsWith('demo-') || String(trigger.id).startsWith('local-')) {
        setTriggers((items) => items.filter((item) => item.id !== trigger.id))
        setDemo(true)
      } else {
        setError(requestError.message || '删除触发规则失败')
      }
    } finally { setRemoving('') }
  }

  return <section className="max-w-6xl space-y-5"><div className="flex flex-wrap items-start justify-between gap-4"><div><p className="text-xs font-semibold uppercase tracking-[0.16em] text-brand-600">任务中心</p><h1 className="mt-1 text-2xl font-semibold text-ink-900">触发与调度</h1><p className="mt-2 text-sm text-slate-500">定义任务何时启动，以及由哪个智能体主动执行。</p></div><div className="flex gap-2"><button onClick={() => setShowForm(!showForm)} className="rounded-lg bg-brand-500 px-4 py-2 text-sm font-medium text-white hover:bg-brand-600"><i className="fas fa-plus mr-2" />新建触发</button><Link to="/tasks" className="rounded-lg border border-slate-200 px-3 py-2 text-sm text-slate-600 hover:bg-white">返回看板</Link></div></div>{showForm && <form onSubmit={create} className="grid gap-3 rounded-xl border border-brand-100 bg-brand-50/50 p-4 md:grid-cols-[1.3fr_180px_1.3fr_1.1fr_auto]"><input value={form.name} onChange={(e) => setForm({ ...form, name: e.target.value })} placeholder="触发规则名称" className="rounded-lg border border-slate-200 bg-white px-3 py-2 text-sm" /><select value={form.type} onChange={(e) => setForm({ ...form, type: e.target.value })} className="rounded-lg border border-slate-200 bg-white px-3 py-2 text-sm"><option value="SCHEDULED">定时</option><option value="WEBHOOK">Webhook</option><option value="EVENT">事件</option></select><input value={form.schedule} onChange={(e) => setForm({ ...form, schedule: e.target.value })} placeholder="Cron / 路径 / 事件名称" className="rounded-lg border border-slate-200 bg-white px-3 py-2 text-sm" /><select required value={form.agentId} onChange={(e) => setForm({ ...form, agentId: e.target.value })} className="rounded-lg border border-slate-200 bg-white px-3 py-2 text-sm"><option value="">选择执行智能体</option>{agents.map((agent) => <option key={agent.id || agent.agentId} value={agent.id || agent.agentId}>{agent.name}</option>)}</select><button className="rounded-lg bg-slate-900 px-4 py-2 text-sm text-white">保存</button></form>}{demo && <div className="rounded-lg border border-amber-100 bg-amber-50 px-4 py-3 text-xs text-amber-700">当前显示本地演示触发规则，接入控制面后将自动替换为真实数据。</div>}{error && <div className="rounded-lg border border-red-100 bg-red-50 px-4 py-3 text-sm text-red-700">{error}</div>}{loading ? <Loading text="加载触发规则..." /> : triggers.length === 0 ? <Empty text="暂无触发规则" /> : <div className="overflow-hidden rounded-xl border border-slate-200 bg-white"><table className="w-full text-left text-sm"><thead className="bg-slate-50 text-xs text-slate-500"><tr><th className="px-5 py-3 font-medium">规则名称</th><th className="px-5 py-3 font-medium">触发方式</th><th className="px-5 py-3 font-medium">规则</th><th className="px-5 py-3 font-medium">目标智能体</th><th className="px-5 py-3 font-medium">状态</th><th className="px-5 py-3 text-right font-medium">操作</th></tr></thead><tbody className="divide-y divide-slate-100">{triggers.map((trigger) => { const agent = agents.find((item) => String(item.id || item.agentId) === String(trigger.agentId)); return <tr key={trigger.id} className="hover:bg-slate-50"><td className="px-5 py-4 font-medium text-slate-800">{trigger.name}</td><td className="px-5 py-4"><span className="rounded-full bg-sky-50 px-2 py-1 text-xs text-sky-700">{labels[trigger.type] || trigger.type || '事件'}</span></td><td className="px-5 py-4 font-mono text-xs text-slate-500">{trigger.schedule || trigger.config?.expression || '—'}</td><td className="px-5 py-4 text-slate-500">{agent?.name || trigger.agentId || trigger.target || '未绑定'}</td><td className="px-5 py-4"><span className={`rounded-full px-2 py-1 text-xs ${trigger.enabled ? 'bg-emerald-50 text-emerald-700' : 'bg-slate-100 text-slate-500'}`}>{trigger.enabled ? '已启用' : '已暂停'}</span></td><td className="px-5 py-4 text-right"><button disabled={removing === trigger.id} onClick={() => removeTrigger(trigger)} className="text-xs font-medium text-red-600 hover:text-red-700 disabled:text-slate-300">{removing === trigger.id ? '删除中…' : '删除'}</button></td></tr> })}</tbody></table></div>}</section>
}

export default TaskTriggersPage
