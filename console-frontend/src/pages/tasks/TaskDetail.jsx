import { Link, useParams } from 'react-router-dom'
import { useEffect, useState } from 'react'
import { taskApi } from '../../services/taskApi'
import { STATUS_LABELS, TASK_TYPES, labelOf } from './taskTypes'

export default function TaskDetail() {
  const { id } = useParams()
  const [task, setTask] = useState(null)
  const [runs, setRuns] = useState([])
  const [selectedRun, setSelectedRun] = useState(null)
  const [error, setError] = useState('')
  const [running, setRunning] = useState(false)
  async function load() { try { const [detail, history] = await Promise.all([taskApi.get(id), taskApi.runs(id)]); setTask(detail); setRuns(history || []); if (history?.[0]) setSelectedRun(await taskApi.runDetail(id, history[0].id)) } catch (e) { setError(e.message) } }
  useEffect(() => { load() }, [id])
  useEffect(() => {
    const status = selectedRun?.run?.status
    if (!selectedRun?.run?.id || !['PENDING', 'RUNNING'].includes(status)) return undefined
    const timer = setInterval(async () => {
      try {
        const detail = await taskApi.runDetail(id, selectedRun.run.id)
        setSelectedRun(detail)
        if (!['PENDING', 'RUNNING'].includes(detail.run?.status)) {
          const history = await taskApi.runs(id)
          setRuns(history || [])
          const taskDetail = await taskApi.get(id)
          setTask(taskDetail)
        }
      } catch (e) { setError(e.message) }
    }, 3000)
    return () => clearInterval(timer)
  }, [id, selectedRun?.run?.id, selectedRun?.run?.status])
  async function runNow() { setRunning(true); try { await taskApi.run(id); await load() } catch (e) { setError(e.message) } finally { setRunning(false) } }
  async function retryRun() { try { await taskApi.retry(id, selectedRun.run.id); await load() } catch (e) { setError(e.message) } }
  async function cancelRun() { try { await taskApi.cancel(id, selectedRun.run.id); await load() } catch (e) { setError(e.message) } }
  if (!task) return <div className="rounded-lg border border-slate-200 bg-white p-8 text-sm text-slate-500">{error || '加载中…'}</div>
  const webhookPath = `/api/v1/tasks/${id}/triggers/webhook`
  return <div className="space-y-6"><div className="flex items-start justify-between"><div><Link to="/tasks" className="text-sm text-brand-700">← 返回任务中心</Link><h1 className="mt-2 text-2xl font-semibold text-slate-900">{task.name}</h1><p className="mt-1 text-sm text-slate-500">{task.goal}</p></div><button onClick={runNow} disabled={running} className="rounded-md bg-brand-600 px-4 py-2 text-sm font-medium text-white disabled:opacity-50">{running ? '提交中…' : '立即执行'}</button></div>{error && <div className="rounded-md bg-rose-50 p-3 text-sm text-rose-700">{error}</div>}<div className="grid gap-4 sm:grid-cols-4"><Info label="任务类型" value={labelOf(TASK_TYPES, task.taskType)} /><Info label="状态" value={STATUS_LABELS[task.status] || task.status} /><Info label="触发方式" value={task.triggerType} /><Info label="智能体" value={task.agentId} /></div>{task.triggerType === 'WEBHOOK' && <section className="rounded-lg border border-indigo-200 bg-indigo-50 p-5"><h2 className="font-medium text-indigo-950">Webhook 触发</h2><p className="mt-1 text-sm text-indigo-900">外部系统调用下面的地址即可创建一次任务运行。请求必须携带每次调用唯一的 <code>Idempotency-Key</code>。</p><code className="mt-3 block overflow-x-auto rounded bg-white px-3 py-2 text-xs text-slate-700">POST {webhookPath}</code><pre className="mt-3 overflow-x-auto rounded bg-slate-900 p-3 text-xs text-slate-100">{`curl -X POST "$BASE_URL${webhookPath}" \\\n  -H 'Idempotency-Key: source-event-20261010-001'`}</pre></section>}<section className="rounded-lg border border-slate-200 bg-white"><div className="border-b border-slate-100 px-5 py-4"><h2 className="font-medium">运行历史</h2></div>{runs.length === 0 ? <p className="p-8 text-sm text-slate-500">还没有运行记录。</p> : <div className="divide-y divide-slate-100">{runs.map((run) => <button key={run.id} onClick={async () => setSelectedRun(await taskApi.runDetail(id, run.id))} className="flex w-full items-center justify-between px-5 py-4 text-left hover:bg-slate-50"><div><p className="font-medium">{STATUS_LABELS[run.status] || run.status}</p><p className="mt-1 text-xs text-slate-500">{run.triggerSource} · {run.id}</p></div><span className="text-xs text-slate-500">{run.errorMessage || '查看执行详情 →'}</span></button>)}</div>}</section>{selectedRun && <section className="rounded-lg border border-slate-200 bg-white"><div className="flex items-center justify-between border-b border-slate-100 px-5 py-4"><h2 className="font-medium">执行步骤与交付物</h2><div className="flex gap-2">{['FAILED', 'PARTIAL_SUCCESS', 'TIMED_OUT'].includes(selectedRun.run.status) && <button onClick={retryRun} className="rounded border border-slate-300 px-3 py-1 text-xs">重试</button>}{selectedRun.run.status === 'PENDING' && <button onClick={cancelRun} className="rounded border border-rose-300 px-3 py-1 text-xs text-rose-700">取消</button>}</div></div><div className="space-y-3 p-5">{(selectedRun.steps || []).map((step) => <div key={step.id} className="rounded-md border border-slate-200 p-3"><p className="font-medium">{step.name}</p><p className="mt-1 text-xs text-slate-500">{step.status} · {step.outputPayload || step.errorMessage || '等待结果'}</p></div>)}{(selectedRun.deliverables || []).map((item) => <div key={item.id} className="rounded-md border border-brand-100 bg-brand-50 p-3"><p className="font-medium">{item.name}</p><p className="mt-1 text-sm text-slate-600">{item.type} · {item.status} {item.resourceUri || ''}</p></div>)}</div></section>}<section className="rounded-lg border border-slate-200 bg-white"><div className="border-b border-slate-100 px-5 py-4"><h2 className="font-medium">业务交付物</h2></div>{(task.deliverables || []).length === 0 ? <p className="p-8 text-sm text-slate-500">执行后将在这里显示报告、文档、数据集、指标、应用或 API 结果。</p> : <div className="grid gap-3 p-5 md:grid-cols-2">{task.deliverables.map((item) => <div key={item.id} className="rounded-md border border-slate-200 p-4"><p className="font-medium">{item.name}</p><p className="mt-1 text-sm text-slate-500">{item.type} · {item.status}</p></div>)}</div>}</section></div>
}

function Info({ label, value }) { return <div className="rounded-lg border border-slate-200 bg-white p-4"><p className="text-xs text-slate-500">{label}</p><p className="mt-2 truncate text-sm font-medium text-slate-900">{value || '-'}</p></div> }
