import { useEffect, useState } from 'react'
import { Link, useNavigate, useSearchParams } from 'react-router-dom'
import { listManagedAgents } from '../services/capabilityService'
import { createTask } from '../services/taskCenterService'
import { Loading } from '../components/common/Loading'

const deliverableTypes = [
  ['REPORT', '报告'], ['DOCUMENT', '文档'], ['DATASET', '数据集'],
  ['METRIC', '指标'], ['APPLICATION', '应用'], ['API_RESPONSE', 'API 返回结果'],
]

const baseForm = { name: '', goal: '', taskType: 'GENERATION', agentId: '', triggerType: 'MANUAL', cron: '', deliverableType: 'REPORT', deliverableName: '', requiresApproval: false }

const templateDefaults = {
  'sales-report': { name: '每日销售日报', goal: '汇总当天销售数据，分析重点变化并生成可供业务团队查看的日报。', taskType: 'ANALYSIS', triggerType: 'SCHEDULED', cron: '0 9 * * *', deliverableType: 'REPORT', deliverableName: '每日销售日报' },
  'ticket-classify': { name: '客服工单自动分类', goal: '接收新工单，识别问题类型和优先级，输出分类结果并分派给对应团队。', taskType: 'EXECUTION', triggerType: 'WEBHOOK', deliverableType: 'DATASET', deliverableName: '工单分类结果' },
  'inventory-alert': { name: '库存预警检查', goal: '定时检查库存指标，识别低库存和异常波动，并生成需要关注的预警结果。', taskType: 'ANALYSIS', triggerType: 'SCHEDULED', cron: '0 8 * * *', deliverableType: 'METRIC', deliverableName: '库存预警指标' },
  'review-delivery': { name: '业务交付审核', goal: '对智能体生成的业务交付物进行人工确认，记录审核意见并决定是否发布。', taskType: 'REVIEW', triggerType: 'MANUAL', deliverableType: 'APPLICATION', deliverableName: '审核后的业务交付物' },
}

function TaskCreatePage() {
  const navigate = useNavigate()
  const [searchParams] = useSearchParams()
  const templateId = searchParams.get('template')
  const [agents, setAgents] = useState([])
  const [loadingAgents, setLoadingAgents] = useState(true)
  const [saving, setSaving] = useState(false)
  const [error, setError] = useState('')
  const [agentsError, setAgentsError] = useState('')
  const [form, setForm] = useState(() => ({ ...baseForm, ...(templateDefaults[templateId] || {}) }))

  // REVIEW 任务自带一道本机复核门禁，与审批门禁互斥（后端也会直接拒）。
  const requiresApproval = form.taskType !== 'REVIEW' && form.requiresApproval

  useEffect(() => {
    listManagedAgents().then(setAgents).catch((e) => setAgentsError(e.message || '智能体列表加载失败')).finally(() => setLoadingAgents(false))
  }, [])

  function update(key, value) { setForm((current) => ({ ...current, [key]: value })) }

  async function submit(event) {
    event.preventDefault()
    if (!form.name.trim() || !form.goal.trim() || !form.agentId || !form.deliverableName.trim()) { setError('请填写任务名称、目标、智能体和交付物名称'); return }
    setSaving(true); setError('')
    try {
      const task = await createTask({
        name: form.name.trim(), goal: form.goal.trim(), taskType: form.taskType, agentId: form.agentId,
        triggerType: form.triggerType, triggerSpec: form.triggerType === 'SCHEDULED' ? JSON.stringify({ cron: form.cron.trim() }) : null,
        requiresApproval: requiresApproval,
        deliverableSpecs: [{ type: form.deliverableType, name: form.deliverableName.trim(), required: true, format: '', qualityRules: '', destinations: '' }],
      })
      navigate(`/tasks/${task.id}`)
    } catch (e) { setError(e.message || '任务创建失败') } finally { setSaving(false) }
  }

  if (loadingAgents) return <Loading text="加载智能体..." />
  if (agentsError) return <div className="rounded-lg border border-red-100 bg-red-50 px-4 py-3 text-sm text-red-700">智能体列表加载失败：{agentsError}</div>
  return <section className="max-w-4xl space-y-5"><div><Link to="/tasks" className="text-sm text-slate-500 hover:text-brand-600"><i className="fas fa-arrow-left mr-2" />任务中心</Link><p className="mt-4 text-xs font-semibold uppercase tracking-[0.16em] text-brand-600">任务中心</p><h1 className="mt-1 text-2xl font-semibold text-ink-900">创建任务</h1><p className="mt-2 text-sm text-slate-500">定义目标、选择执行智能体，并明确最终要交付的业务结果。</p></div><form onSubmit={submit} className="space-y-6 rounded-xl border border-slate-200 bg-white p-6"><fieldset className="space-y-4"><legend className="text-base font-semibold text-slate-800">任务目标</legend><div><label className="mb-1 block text-sm font-medium text-slate-700">任务名称</label><input value={form.name} onChange={(e) => update('name', e.target.value)} placeholder="例如：生成本周销售周报" className="w-full rounded-lg border border-slate-200 px-3 py-2 text-sm outline-none focus:border-brand-400" /></div><div><label className="mb-1 block text-sm font-medium text-slate-700">要完成什么</label><textarea rows="3" value={form.goal} onChange={(e) => update('goal', e.target.value)} placeholder="描述任务目标、范围和成功标准" className="w-full resize-none rounded-lg border border-slate-200 px-3 py-2 text-sm outline-none focus:border-brand-400" /></div></fieldset><fieldset className="space-y-4 border-t border-slate-100 pt-5"><legend className="text-base font-semibold text-slate-800">执行配置</legend><div className="grid gap-4 md:grid-cols-2"><div><label className="mb-1 block text-sm font-medium text-slate-700">任务类型</label><select value={form.taskType} onChange={(e) => update('taskType', e.target.value)} className="w-full rounded-lg border border-slate-200 px-3 py-2 text-sm"><option value="GENERATION">内容生成</option><option value="ANALYSIS">分析任务</option><option value="EXECUTION">执行任务</option><option value="SYNC">数据同步</option><option value="REVIEW">审核任务</option></select></div><div><label className="mb-1 block text-sm font-medium text-slate-700">执行智能体</label><select value={form.agentId} onChange={(e) => update('agentId', e.target.value)} className="w-full rounded-lg border border-slate-200 px-3 py-2 text-sm"><option value="">请选择智能体</option>{agents.map((agent) => <option key={agent.id || agent.agentId} value={agent.id || agent.agentId}>{agent.name}</option>)}</select></div><div><label className="mb-1 block text-sm font-medium text-slate-700">触发方式</label><select value={form.triggerType} onChange={(e) => update('triggerType', e.target.value)} className="w-full rounded-lg border border-slate-200 px-3 py-2 text-sm"><option value="MANUAL">手动执行</option><option value="SCHEDULED">定时执行</option><option value="WEBHOOK">Webhook</option></select></div>{form.triggerType === 'SCHEDULED' && <div><label className="mb-1 block text-sm font-medium text-slate-700">Cron 表达式</label><input value={form.cron} onChange={(e) => update('cron', e.target.value)} placeholder="0 9 * * *" className="w-full rounded-lg border border-slate-200 px-3 py-2 text-sm" /></div>}</div><div className="rounded-lg border border-slate-200 bg-slate-50 px-4 py-3"><label className="flex items-start gap-3 text-sm text-slate-700"><input type="checkbox" checked={requiresApproval} disabled={form.taskType === 'REVIEW'} onChange={(e) => update('requiresApproval', e.target.checked)} className="mt-0.5 h-4 w-4 rounded border-slate-300 text-brand-500 disabled:bg-slate-200" /><span><span className="block font-medium">需要审批后才生效</span><span className="mt-1 block text-xs text-slate-500">{form.taskType === 'REVIEW' ? '审核任务本身已带一道复核门禁，不能再叠加审批门禁。' : '执行完成后交付物先被扣住，提交到审批中心由人批准后才生效。'}</span></span></label></div></fieldset><fieldset className="space-y-4 border-t border-slate-100 pt-5"><legend className="text-base font-semibold text-slate-800">业务交付物</legend><div className="grid gap-4 md:grid-cols-2"><div><label className="mb-1 block text-sm font-medium text-slate-700">交付物类型</label><select value={form.deliverableType} onChange={(e) => update('deliverableType', e.target.value)} className="w-full rounded-lg border border-slate-200 px-3 py-2 text-sm">{deliverableTypes.map(([value, label]) => <option key={value} value={value}>{label}</option>)}</select></div><div><label className="mb-1 block text-sm font-medium text-slate-700">交付物名称</label><input value={form.deliverableName} onChange={(e) => update('deliverableName', e.target.value)} placeholder="例如：华东区销售周报" className="w-full rounded-lg border border-slate-200 px-3 py-2 text-sm" /></div></div></fieldset>{error && <div className="rounded-lg border border-red-100 bg-red-50 px-4 py-3 text-sm text-red-700">{error}</div>}<div className="flex justify-end gap-3 border-t border-slate-100 pt-5"><Link to="/tasks" className="rounded-lg border border-slate-200 px-4 py-2 text-sm text-slate-600">取消</Link><button disabled={saving} className="rounded-lg bg-brand-500 px-5 py-2 text-sm font-medium text-white hover:bg-brand-600 disabled:bg-slate-300">{saving ? '创建中…' : '创建任务'}</button></div></form></section>
}

export default TaskCreatePage
