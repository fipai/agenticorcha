import { useEffect, useState } from 'react'
import { Link, useNavigate } from 'react-router-dom'
import { createManagedAgent, getManagedAgentConfig, listManagedAgents, publishManagedAgent, updateManagedAgentConfig } from '../services/capabilityService'
import DemoDataChip from '../components/common/DemoDataChip'
import { Loading, Empty } from '../components/common/Loading'

function statusClass(status) {
  if (['published', 'RUNNING', 'ACTIVE'].includes(status)) return 'bg-emerald-50 text-emerald-700'
  if (['PENDING', 'DRAFT'].includes(status)) return 'bg-amber-50 text-amber-700'
  return 'bg-slate-100 text-slate-500'
}

function CapabilitiesAgentsPage() {
  const navigate = useNavigate()
  const [agents, setAgents] = useState([])
  const [keyword, setKeyword] = useState('')
  const [loading, setLoading] = useState(true)
  const [error, setError] = useState('')
  const [creating, setCreating] = useState(false)
  const [editing, setEditing] = useState(null)
  const [savingConfig, setSavingConfig] = useState(false)
  const [form, setForm] = useState({ name: '', description: '' })

  async function load() {
    setLoading(true)
    setError('')
    try {
      setAgents(await listManagedAgents())
    } catch (e) {
      setError(e.message || '智能体加载失败')
    } finally {
      setLoading(false)
    }
  }

  useEffect(() => { load() }, [])

  async function submit(event) {
    event.preventDefault()
    if (!form.name.trim()) return
    setCreating(true)
    setError('')
    try {
      const created = await createManagedAgent({
        name: form.name.trim(),
        description: form.description.trim(),
      })
      const id = created?.id || created?.agentId
      setForm({ name: '', description: '' })
      if (id) navigate('/capabilities/agents')
      await load()
    } catch (e) {
      setError(e.message || '智能体创建失败')
    } finally {
      setCreating(false)
    }
  }

  async function openConfig(agent) {
    const id = agent.id || agent.agentId
    setError('')
    try {
      const config = await getManagedAgentConfig(id)
      setEditing({ id, name: agent.name, systemPrompt: config.system_prompt || config.systemPrompt || '', modelId: config.model_id || config.modelId || '', skillIds: (config.skill_ids || config.skillIds || []).join(', '), resourceIds: (config.resource_ids || config.resourceIds || []).join(', ') })
    } catch (e) { setError(e.message || '智能体配置加载失败') }
  }

  async function saveConfig(event) {
    event.preventDefault(); setSavingConfig(true); setError('')
    try {
      await updateManagedAgentConfig(editing.id, { system_prompt: editing.systemPrompt, model_id: editing.modelId, skill_ids: editing.skillIds.split(',').map((value) => value.trim()).filter(Boolean), resource_ids: editing.resourceIds.split(',').map((value) => value.trim()).filter(Boolean) })
      setEditing(null)
    } catch (e) { setError(e.message || '智能体配置保存失败') } finally { setSavingConfig(false) }
  }

  async function publish(id) {
    try { await publishManagedAgent(id); await load() } catch (e) { setError(e.message || '智能体发布失败') }
  }

  const filtered = agents.filter((agent) => {
    const text = `${agent.name || ''} ${agent.description || agent.desc || ''}`
    return text.toLowerCase().includes(keyword.toLowerCase())
  })

  return (
    <section className="max-w-6xl space-y-5">
      <div className="flex flex-wrap items-start justify-between gap-4">
        <div>
          <p className="text-xs font-semibold uppercase tracking-[0.16em] text-brand-600">能力配置</p>
          <h1 className="mt-1 text-2xl font-semibold text-ink-900">智能体</h1>
          <p className="mt-2 text-sm text-slate-500">配置任务的执行者，发布后可被任务和流程复用。</p>
        </div>
        <Link to="#create-agent" className="rounded-lg bg-brand-500 px-4 py-2 text-sm font-medium text-white hover:bg-brand-600">
          <i className="fas fa-plus mr-2" />新建智能体
        </Link>
      </div>

      <form id="create-agent" onSubmit={submit} className="grid gap-3 rounded-xl border border-brand-100 bg-brand-50/50 p-4 md:grid-cols-[1fr_1.5fr_auto]">
        <input
          value={form.name}
          onChange={(event) => setForm({ ...form, name: event.target.value })}
          placeholder="智能体名称，例如：销售分析助手"
          className="rounded-lg border border-slate-200 bg-white px-3 py-2 text-sm outline-none focus:border-brand-400"
        />
        <input
          value={form.description}
          onChange={(event) => setForm({ ...form, description: event.target.value })}
          placeholder="能力描述（可选）"
          className="rounded-lg border border-slate-200 bg-white px-3 py-2 text-sm outline-none focus:border-brand-400"
        />
        <button disabled={creating || !form.name.trim()} className="rounded-lg bg-slate-900 px-4 py-2 text-sm font-medium text-white disabled:cursor-not-allowed disabled:bg-slate-300">
          {creating ? '创建中…' : '创建'}
        </button>
      </form>

      <div className="flex items-center justify-between gap-3">
        <div className="relative max-w-sm flex-1">
          <i className="fas fa-search absolute left-3 top-1/2 -translate-y-1/2 text-sm text-slate-400" />
          <input value={keyword} onChange={(event) => setKeyword(event.target.value)} placeholder="搜索智能体" className="w-full rounded-lg border border-slate-200 bg-white py-2 pl-9 pr-3 text-sm outline-none focus:border-brand-400" />
        </div>
        <button onClick={load} className="rounded-lg border border-slate-200 px-3 py-2 text-sm text-slate-500 hover:bg-white">
          <i className="fas fa-rotate mr-1" />刷新
        </button>
      </div>

      {error && <div className="rounded-lg border border-red-100 bg-red-50 px-4 py-3 text-sm text-red-700">{error}</div>}
      {loading ? <Loading text="加载智能体..." /> : filtered.length === 0 ? <Empty text="暂无匹配的智能体" /> : (
        <div className="grid gap-4 md:grid-cols-2 xl:grid-cols-3">
          {filtered.map((agent) => {
            const id = agent.id || agent.agentId
            const status = agent.status || 'DRAFT'
            return (
              <article key={id} className="rounded-xl border border-slate-200 bg-white p-5 shadow-sm transition hover:-translate-y-0.5 hover:border-brand-200 hover:shadow-md">
                <div className="flex items-start justify-between gap-3">
                  <div className="flex min-w-0 items-center gap-3">
                    <div className="flex h-10 w-10 shrink-0 items-center justify-center rounded-xl bg-brand-50 text-brand-600"><i className="fas fa-robot" /></div>
                    <div className="min-w-0"><h2 className="truncate font-semibold text-slate-800 flex items-center gap-2">{agent.name || '未命名智能体'}{agent.dataSource === 'DEMO' && <DemoDataChip />}</h2><p className="truncate text-xs text-slate-400">{agent.version ? `版本 ${agent.version}` : '尚未发布'}</p></div>
                  </div>
                  <span className={`rounded-full px-2 py-1 text-xs ${statusClass(status)}`}>{status}</span>
                </div>
                <p className="mt-4 min-h-10 text-sm leading-5 text-slate-500">{agent.description || agent.desc || '暂无能力描述'}</p>
                <div className="mt-5 flex items-center justify-between border-t border-slate-100 pt-4">
                  <span className="text-xs text-slate-400">可绑定到任务和流程</span>
                  <div className="flex items-center gap-3"><button onClick={() => openConfig(agent)} className="text-sm font-medium text-slate-600 hover:text-brand-600">配置</button>{String(status).toLowerCase() !== 'published' && <button onClick={() => publish(id)} className="text-sm font-medium text-brand-600 hover:text-brand-700">发布</button>}<button onClick={() => navigate(`/chat?agentId=${encodeURIComponent(id)}`)} className="text-sm font-medium text-brand-600 hover:text-brand-700">使用 <i className="fas fa-arrow-right ml-1 text-xs" /></button></div>
                </div>
              </article>
            )
          })}
        </div>
      )}
      {editing && <form onSubmit={saveConfig} className="rounded-xl border border-brand-200 bg-brand-50/40 p-5"><div className="flex items-start justify-between gap-3"><div><p className="text-xs font-semibold uppercase tracking-[0.16em] text-brand-600">智能体配置</p><h2 className="mt-1 text-lg font-semibold text-slate-800">{editing.name}</h2></div><button type="button" onClick={() => setEditing(null)} className="text-slate-400 hover:text-slate-600"><i className="fas fa-xmark" /></button></div><div className="mt-4 grid gap-4 md:grid-cols-2"><div><label className="mb-1 block text-sm font-medium text-slate-700">模型标识</label><input value={editing.modelId} onChange={(e) => setEditing({ ...editing, modelId: e.target.value })} placeholder="例如：gpt-4o" className="w-full rounded-lg border border-slate-200 bg-white px-3 py-2 text-sm" /></div><div><label className="mb-1 block text-sm font-medium text-slate-700">技能 ID（逗号分隔）</label><input value={editing.skillIds} onChange={(e) => setEditing({ ...editing, skillIds: e.target.value })} placeholder="skill-001, skill-002" className="w-full rounded-lg border border-slate-200 bg-white px-3 py-2 text-sm" /></div><div><label className="mb-1 block text-sm font-medium text-slate-700">资源 ID（逗号分隔）</label><input value={editing.resourceIds} onChange={(e) => setEditing({ ...editing, resourceIds: e.target.value })} placeholder="resource-001" className="w-full rounded-lg border border-slate-200 bg-white px-3 py-2 text-sm" /></div><div className="md:row-span-2"><label className="mb-1 block text-sm font-medium text-slate-700">系统提示词</label><textarea rows="6" value={editing.systemPrompt} onChange={(e) => setEditing({ ...editing, systemPrompt: e.target.value })} placeholder="定义智能体的角色、目标和执行边界" className="w-full resize-none rounded-lg border border-slate-200 bg-white px-3 py-2 text-sm" /></div></div><div className="mt-4 flex justify-end"><button disabled={savingConfig} className="rounded-lg bg-brand-500 px-4 py-2 text-sm font-medium text-white disabled:bg-slate-300">{savingConfig ? '保存中…' : '保存配置'}</button></div></form>}
    </section>
  )
}

export default CapabilitiesAgentsPage
