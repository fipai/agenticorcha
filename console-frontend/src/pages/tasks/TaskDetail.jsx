import { Link, useParams } from 'react-router-dom'
import { useEffect, useState } from 'react'
import { taskApi } from '../../services/taskApi'
import { STATUS_LABELS, TASK_TYPES, labelOf } from './taskTypes'

export default function TaskDetail() {
  const { id } = useParams()
  const [task, setTask] = useState(null)
  const [runs, setRuns] = useState([])
  const [error, setError] = useState('')
  const [running, setRunning] = useState(false)
  async function load() { try { const [detail, history] = await Promise.all([taskApi.get(id), taskApi.runs(id)]); setTask(detail); setRuns(history || []) } catch (e) { setError(e.message) } }
  useEffect(() => { load() }, [id])
  async function runNow() { setRunning(true); try { await taskApi.run(id); await load() } catch (e) { setError(e.message) } finally { setRunning(false) } }
  if (!task) return <div className="rounded-lg border border-slate-200 bg-white p-8 text-sm text-slate-500">{error || '加载中…'}</div>
  return <div className="space-y-6"><div className="flex items-start justify-between"><div><Link to="/tasks" className="text-sm text-brand-700">← 返回任务中心</Link><h1 className="mt-2 text-2xl font-semibold text-slate-900">{task.name}</h1><p className="mt-1 text-sm text-slate-500">{task.goal}</p></div><button onClick={runNow} disabled={running} className="rounded-md bg-brand-600 px-4 py-2 text-sm font-medium text-white disabled:opacity-50">{running ? '提交中…' : '立即执行'}</button></div>{error && <div className="rounded-md bg-rose-50 p-3 text-sm text-rose-700">{error}</div>}<div className="grid gap-4 sm:grid-cols-4"><Info label="任务类型" value={labelOf(TASK_TYPES, task.taskType)} /><Info label="状态" value={STATUS_LABELS[task.status] || task.status} /><Info label="触发方式" value={task.triggerType} /><Info label="智能体" value={task.agentId} /></div><section className="rounded-lg border border-slate-200 bg-white"><div className="border-b border-slate-100 px-5 py-4"><h2 className="font-medium">运行历史</h2></div>{runs.length === 0 ? <p className="p-8 text-sm text-slate-500">还没有运行记录。</p> : <div className="divide-y divide-slate-100">{runs.map((run) => <div key={run.id} className="flex items-center justify-between px-5 py-4"><div><p className="font-medium">{STATUS_LABELS[run.status] || run.status}</p><p className="mt-1 text-xs text-slate-500">{run.triggerSource} · {run.id}</p></div><span className="text-xs text-slate-500">{run.errorMessage || '等待执行器处理'}</span></div>)}</div>}</section><section className="rounded-lg border border-slate-200 bg-white"><div className="border-b border-slate-100 px-5 py-4"><h2 className="font-medium">业务交付物</h2></div>{(task.deliverables || []).length === 0 ? <p className="p-8 text-sm text-slate-500">执行后将在这里显示报告、文档、数据集、指标、应用或 API 结果。</p> : <div className="grid gap-3 p-5 md:grid-cols-2">{task.deliverables.map((item) => <div key={item.id} className="rounded-md border border-slate-200 p-4"><p className="font-medium">{item.name}</p><p className="mt-1 text-sm text-slate-500">{item.type} · {item.status}</p></div>)}</div>}</section></div>
}

function Info({ label, value }) { return <div className="rounded-lg border border-slate-200 bg-white p-4"><p className="text-xs text-slate-500">{label}</p><p className="mt-2 truncate text-sm font-medium text-slate-900">{value || '-'}</p></div> }
