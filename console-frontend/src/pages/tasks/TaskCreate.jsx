import { useState } from 'react'
import { useNavigate } from 'react-router-dom'
import { taskApi } from '../../services/taskApi'
import { DELIVERABLE_TYPES, TASK_TYPES, labelOf } from './taskTypes'

export default function TaskCreate() {
  const navigate = useNavigate()
  const [form, setForm] = useState({ name: '', goal: '', taskType: 'GENERATION', agentId: '', deliverableType: 'REPORT', deliverableName: '' })
  const [error, setError] = useState('')
  const update = (key) => (event) => setForm((current) => ({ ...current, [key]: event.target.value }))
  async function submit(event) {
    event.preventDefault()
    if (!form.name.trim() || !form.goal.trim() || !form.agentId.trim() || !form.deliverableName.trim()) { setError('请填写任务名称、目标、智能体和业务交付物。'); return }
    try {
      const task = await taskApi.create({ name: form.name, goal: form.goal, taskType: form.taskType, agentId: form.agentId, triggerType: 'MANUAL', deliverableSpecs: [{ type: form.deliverableType, name: form.deliverableName, required: true }] })
      navigate(`/tasks/${task.id}`)
    } catch (e) { setError(e.message) }
  }
  return <div className="mx-auto max-w-3xl space-y-5"><div><h1 className="text-2xl font-semibold text-slate-900">创建任务</h1><p className="mt-1 text-sm text-slate-500">先定义业务目标，再选择智能体和期望交付物。</p></div><form onSubmit={submit} className="space-y-6 rounded-lg border border-slate-200 bg-white p-6"><section className="space-y-4"><h2 className="font-medium text-slate-900">任务目标</h2><label className="block text-sm text-slate-700">任务名称<input value={form.name} onChange={update('name')} className="mt-1 w-full rounded-md border border-slate-300 px-3 py-2" placeholder="例如：华东区销售周报" /></label><label className="block text-sm text-slate-700">业务目标<textarea value={form.goal} onChange={update('goal')} rows="4" className="mt-1 w-full rounded-md border border-slate-300 px-3 py-2" placeholder="描述智能体要完成的业务目标和范围。" /></label></section><section className="grid gap-4 sm:grid-cols-2"><label className="text-sm text-slate-700">任务类型<select value={form.taskType} onChange={update('taskType')} className="mt-1 w-full rounded-md border border-slate-300 px-3 py-2">{TASK_TYPES.map(([key, value]) => <option key={key} value={key}>{value}</option>)}</select></label><label className="text-sm text-slate-700">绑定智能体<input value={form.agentId} onChange={update('agentId')} className="mt-1 w-full rounded-md border border-slate-300 px-3 py-2" placeholder="选择或输入智能体 ID" /></label></section><section className="space-y-4"><h2 className="font-medium text-slate-900">业务交付物</h2><div className="grid gap-4 sm:grid-cols-2"><label className="text-sm text-slate-700">交付类型<select value={form.deliverableType} onChange={update('deliverableType')} className="mt-1 w-full rounded-md border border-slate-300 px-3 py-2">{DELIVERABLE_TYPES.map(([key, value]) => <option key={key} value={key}>{value}</option>)}</select></label><label className="text-sm text-slate-700">交付物名称<input value={form.deliverableName} onChange={update('deliverableName')} className="mt-1 w-full rounded-md border border-slate-300 px-3 py-2" placeholder={`例如：${labelOf(DELIVERABLE_TYPES, form.deliverableType)}`} /></label></div></section>{error && <p className="rounded-md bg-rose-50 p-3 text-sm text-rose-700">{error}</p>}<div className="flex justify-end gap-3"><button type="button" onClick={() => navigate('/tasks')} className="rounded-md border border-slate-300 px-4 py-2 text-sm">取消</button><button className="rounded-md bg-brand-600 px-4 py-2 text-sm font-medium text-white">创建任务</button></div></form></div>
}
