import { useEffect, useMemo, useState } from 'react'
import { Link } from 'react-router-dom'
import { listManagedAgents, listManagedSkills } from '../services/capabilityService'
import { createWorkflow, listWorkflows, updateWorkflow } from '../services/workflowService'
import { Loading } from '../components/common/Loading'

const nodeTypes = [
  { type: 'agent', label: '智能体', icon: 'fa-robot', description: '调用已配置的 Agent' },
  { type: 'skill', label: '技能', icon: 'fa-wand-magic-sparkles', description: '执行一个可复用技能' },
  { type: 'condition', label: '条件分支', icon: 'fa-code-branch', description: '根据结果选择路径' },
  { type: 'parallel', label: '并行处理', icon: 'fa-code-fork', description: '同时执行多个节点' },
  { type: 'approval', label: '人工审核', icon: 'fa-user-check', description: '暂停等待业务确认' },
  { type: 'artifact', label: '业务交付物', icon: 'fa-file-circle-check', description: '产出报告、数据或应用' },
]

const fallbackWorkflows = [
  { id: 'demo-sales-report', name: '销售周报生成流程', description: '拉取数据、分析销售变化并生成业务报告', published: true, nodes: [{ id: 'n1', type: 'skill', name: '获取销售数据', config: {} }, { id: 'n2', type: 'agent', name: '销售分析助手', config: {} }, { id: 'n3', type: 'artifact', name: '生成销售周报', config: {} }], edges: [{ from: 'n1', to: 'n2', condition: '' }, { from: 'n2', to: 'n3', condition: '' }], entryNodeId: 'n1' },
  { id: 'demo-review', name: '业务交付审核流程', description: '生成交付物后进入人工审核，确认后发布', published: false, nodes: [{ id: 'n1', type: 'agent', name: '业务分析助手', config: {} }, { id: 'n2', type: 'approval', name: '业务负责人审核', config: {} }, { id: 'n3', type: 'artifact', name: '发布交付物', config: {} }], edges: [{ from: 'n1', to: 'n2', condition: '' }, { from: 'n2', to: 'n3', condition: '' }], entryNodeId: 'n1' },
]

function newNode(type, index) {
  const definition = nodeTypes.find((item) => item.type === type) || nodeTypes[0]
  return { id: `n${Date.now()}-${index}`, type, name: definition.label, config: {} }
}

function normalizeWorkflow(workflow) {
  return { ...workflow, nodes: workflow.nodes || [], edges: workflow.edges || [] }
}

function WorkflowBuilderPage() {
  const [workflows, setWorkflows] = useState([])
  const [agents, setAgents] = useState([])
  const [skills, setSkills] = useState([])
  const [selectedId, setSelectedId] = useState('')
  const [draft, setDraft] = useState(null)
  const [loading, setLoading] = useState(true)
  const [saving, setSaving] = useState(false)
  const [error, setError] = useState('')
  const [notice, setNotice] = useState('')

  async function load() {
    setLoading(true)
    setError('')
    try {
      const [items, agentItems, skillItems] = await Promise.all([listWorkflows(), listManagedAgents(), listManagedSkills()])
      setWorkflows(items.map(normalizeWorkflow))
      setAgents(agentItems)
      setSkills(skillItems)
      if (items.length) setSelectedId(items[0].id)
    } catch (e) {
      setWorkflows(fallbackWorkflows)
      setSelectedId(fallbackWorkflows[0].id)
      setNotice('当前展示示例流程，连接控制面后可保存真实流程。')
      try { setAgents(await listManagedAgents()) } catch {}
      try { setSkills(await listManagedSkills()) } catch {}
    } finally { setLoading(false) }
  }

  useEffect(() => { load() }, [])

  useEffect(() => {
    const selected = workflows.find((workflow) => workflow.id === selectedId)
    if (selected) setDraft(normalizeWorkflow(selected))
  }, [selectedId, workflows])

  const selectedNode = draft?.nodes.find((node) => node.id === draft.selectedNodeId) || draft?.nodes[0]
  const nodeIndex = useMemo(() => new Map((draft?.nodes || []).map((node) => [node.id, node])), [draft])

  function updateDraft(patch) { setDraft((current) => ({ ...current, ...patch })) }

  function addNode(type) {
    const node = newNode(type, draft.nodes.length + 1)
    const previous = draft.nodes[draft.nodes.length - 1]
    const edges = previous ? [...draft.edges, { from: previous.id, to: node.id, condition: '' }] : draft.edges
    updateDraft({ nodes: [...draft.nodes, node], edges, selectedNodeId: node.id })
  }

  function updateNode(patch) {
    updateDraft({ nodes: draft.nodes.map((node) => node.id === selectedNode.id ? { ...node, ...patch } : node) })
  }

  function removeNode() {
    if (!selectedNode) return
    const nodes = draft.nodes.filter((node) => node.id !== selectedNode.id)
    const edges = draft.edges.filter((edge) => edge.from !== selectedNode.id && edge.to !== selectedNode.id)
    updateDraft({ nodes, edges, selectedNodeId: nodes[0]?.id || '' })
  }

  function validate() {
    if (!draft.name.trim()) return '请填写流程名称'
    if (!draft.nodes.length) return '流程至少需要一个节点'
    if (!draft.entryNodeId || !nodeIndex.has(draft.entryNodeId)) return '请选择有效的入口节点'
    if (draft.nodes.length > 1 && draft.edges.length < draft.nodes.length - 1) return '流程存在未连接节点'
    return ''
  }

  async function save() {
    const validation = validate()
    if (validation) { setError(validation); return }
    setSaving(true); setError(''); setNotice('')
    const payload = { name: draft.name.trim(), description: draft.description || '', nodes: draft.nodes, edges: draft.edges, entryNodeId: draft.entryNodeId || draft.nodes[0].id, published: Boolean(draft.published) }
    try {
      const saved = draft.id?.startsWith('demo-') ? await createWorkflow(payload) : await updateWorkflow(draft.id, payload)
      const normalized = normalizeWorkflow(saved)
      setWorkflows((current) => [normalized, ...current.filter((item) => item.id !== normalized.id)])
      setSelectedId(normalized.id)
      setNotice('流程已保存。')
    } catch (e) { setError(e.message || '流程保存失败，当前账号可能没有流程编辑权限。') } finally { setSaving(false) }
  }

  if (loading) return <Loading text="加载流程编排..." />

  return <section className="max-w-[1500px] space-y-5">
    <div className="flex flex-wrap items-start justify-between gap-4"><div><Link to="/tasks" className="text-sm text-slate-500 hover:text-brand-600"><i className="fas fa-arrow-left mr-2" />任务中心</Link><p className="mt-4 text-xs font-semibold uppercase tracking-[0.16em] text-brand-600">任务中心</p><h1 className="mt-1 text-2xl font-semibold text-ink-900">流程编排</h1><p className="mt-2 text-sm text-slate-500">把智能体、技能和人工审核串成可复用的任务执行流程。</p></div><div className="flex gap-2"><button onClick={() => { setDraft({ id: `draft-${Date.now()}`, name: '未命名流程', description: '', nodes: [], edges: [], entryNodeId: '', published: false }); setSelectedId('') }} className="rounded-lg border border-slate-200 bg-white px-3 py-2 text-sm text-slate-600 hover:bg-slate-50"><i className="fas fa-plus mr-2" />新建流程</button><button onClick={save} disabled={saving || !draft} className="rounded-lg bg-brand-500 px-4 py-2 text-sm font-medium text-white hover:bg-brand-600 disabled:bg-slate-300">{saving ? '保存中…' : '保存流程'}</button></div></div>
    {notice && <div className="rounded-lg border border-brand-100 bg-brand-50 px-4 py-3 text-sm text-brand-700">{notice}</div>}
    {error && <div className="rounded-lg border border-red-100 bg-red-50 px-4 py-3 text-sm text-red-700">{error}</div>}
    <div className="grid min-h-[650px] gap-4 xl:grid-cols-[220px_minmax(500px,1fr)_300px]">
      <aside className="rounded-xl border border-slate-200 bg-white p-4"><h2 className="font-semibold text-slate-800">我的流程</h2><div className="mt-3 space-y-2">{workflows.map((workflow) => <button key={workflow.id} onClick={() => setSelectedId(workflow.id)} className={`w-full rounded-lg border px-3 py-3 text-left ${selectedId === workflow.id ? 'border-brand-300 bg-brand-50' : 'border-slate-100 hover:border-slate-200'}`}><p className="truncate text-sm font-medium text-slate-700">{workflow.name}</p><p className="mt-1 text-xs text-slate-400">{workflow.nodes.length} 个节点 · {workflow.published ? '已发布' : '草稿'}</p></button>)}</div></aside>
      <main className="rounded-xl border border-slate-200 bg-slate-50 p-5"><div className="mb-4 flex items-center gap-3"><input value={draft?.name || ''} onChange={(event) => updateDraft({ name: event.target.value })} placeholder="流程名称" className="min-w-0 flex-1 rounded-lg border border-slate-200 bg-white px-3 py-2 text-sm font-semibold outline-none focus:border-brand-400" /><select value={draft?.entryNodeId || ''} onChange={(event) => updateDraft({ entryNodeId: event.target.value })} className="rounded-lg border border-slate-200 bg-white px-3 py-2 text-sm"><option value="">选择入口节点</option>{(draft?.nodes || []).map((node) => <option key={node.id} value={node.id}>{node.name}</option>)}</select></div><div className="rounded-xl border border-dashed border-slate-300 bg-white p-5"><p className="mb-4 text-xs font-medium text-slate-400">执行链路 · 从上到下执行</p>{(draft?.nodes || []).length === 0 ? <div className="flex min-h-[420px] items-center justify-center text-center text-sm text-slate-400"><div><i className="fas fa-diagram-project mb-3 text-3xl" /><p>从左侧添加第一个节点</p></div></div> : <div className="mx-auto max-w-lg space-y-3">{draft.nodes.map((node, index) => { const definition = nodeTypes.find((item) => item.type === node.type) || nodeTypes[0]; return <div key={node.id}><button onClick={() => updateDraft({ selectedNodeId: node.id })} className={`flex w-full items-center gap-3 rounded-xl border p-4 text-left shadow-sm ${selectedNode?.id === node.id ? 'border-brand-400 ring-2 ring-brand-100' : 'border-slate-200 hover:border-brand-200'}`}><span className="flex h-10 w-10 items-center justify-center rounded-lg bg-brand-50 text-brand-600"><i className={`fas ${definition.icon}`} /></span><span className="min-w-0 flex-1"><span className="block text-xs text-slate-400">{definition.label}</span><span className="block truncate font-medium text-slate-700">{node.name}</span></span><i className="fas fa-grip-vertical text-slate-300" /></button>{index < draft.nodes.length - 1 && <div className="flex justify-center py-1 text-slate-300"><i className="fas fa-arrow-down" /></div>}</div> })}</div>}</div></main>
      <aside className="space-y-4"><div className="rounded-xl border border-slate-200 bg-white p-4"><h2 className="font-semibold text-slate-800">节点库</h2><div className="mt-3 space-y-2">{nodeTypes.map((item) => <button key={item.type} onClick={() => addNode(item.type)} className="flex w-full items-center gap-3 rounded-lg border border-slate-100 p-3 text-left hover:border-brand-200 hover:bg-brand-50"><i className={`fas ${item.icon} w-5 text-center text-brand-600`} /><span><span className="block text-sm font-medium text-slate-700">{item.label}</span><span className="block text-xs text-slate-400">{item.description}</span></span></button>)}</div></div><div className="rounded-xl border border-slate-200 bg-white p-4"><h2 className="font-semibold text-slate-800">节点配置</h2>{selectedNode ? <div className="mt-3 space-y-3"><input value={selectedNode.name} onChange={(event) => updateNode({ name: event.target.value })} className="w-full rounded-lg border border-slate-200 px-3 py-2 text-sm" /><div><label className="mb-1 block text-xs text-slate-400">绑定资源</label><select value={selectedNode.config?.resourceId || ''} onChange={(event) => updateNode({ config: { ...selectedNode.config, resourceId: event.target.value } })} className="w-full rounded-lg border border-slate-200 px-3 py-2 text-sm"><option value="">不绑定</option>{selectedNode.type === 'agent' ? agents.map((item) => <option key={item.id || item.agentId} value={item.id || item.agentId}>{item.name}</option>) : skills.map((item) => <option key={item.id || item.skillId} value={item.id || item.skillId}>{item.name}</option>)}</select></div><button onClick={removeNode} className="text-sm text-red-500 hover:text-red-700"><i className="fas fa-trash mr-1" />删除节点</button></div> : <p className="mt-3 text-sm text-slate-400">选择画布中的节点进行配置</p>}</div></aside>
    </div>
  </section>
}

export default WorkflowBuilderPage
