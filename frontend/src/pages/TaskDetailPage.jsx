import { useEffect, useState } from 'react'
import { Link, useParams } from 'react-router-dom'
import { useArtifacts, useTasks } from '../hooks/useData'
import { cancelTaskRun, decideReview, getTaskCenterTask, getTaskRunDetail, listTaskRuns, readApprovalState, retryTask, runTask } from '../services/taskCenterService'
import { Loading, Empty } from '../components/common/Loading'

export default function TaskDetailPage() {
  const { taskId } = useParams()
  const fallbackTasks = useTasks()
  const fallbackArtifacts = useArtifacts()
  const [task, setTask] = useState(null)
  const [runs, setRuns] = useState([])
  const [runDetail, setRunDetail] = useState(null)
  const [loading, setLoading] = useState(true)
  const [source, setSource] = useState('兼容接口')
  const [action, setAction] = useState('')
  const [message, setMessage] = useState('')

  async function load() {
    setLoading(true)
    try {
      const [detail, taskRuns] = await Promise.all([getTaskCenterTask(taskId), listTaskRuns(taskId)])
      const nextRuns = Array.isArray(taskRuns) ? taskRuns : taskRuns?.items || []
      setTask(detail); setRuns(nextRuns); setRunDetail(null); setSource('任务控制面')
      if (nextRuns[0]?.id) {
        try { setRunDetail(await getTaskRunDetail(taskId, nextRuns[0].id)) } catch { setRunDetail(null) }
      }
    } catch {
      setTask((fallbackTasks.data || []).find((item) => String(item.id) === String(taskId)) || null); setRuns([]); setRunDetail(null)
    } finally { setLoading(false) }
  }

  useEffect(() => { if (!fallbackTasks.loading) load() }, [taskId, fallbackTasks.loading])

  async function operate(name, fn) {
    setAction(name); setMessage('')
    try { await fn(); setMessage('操作成功'); await load() } catch (error) { setMessage(error.message || '操作失败') } finally { setAction('') }
  }

  if (loading) return <Loading text="加载任务详情..." />
  if (!task) return <section className="rounded-xl border border-slate-200 bg-white p-8"><h1 className="text-xl font-semibold text-slate-800">任务不存在</h1><Link to="/tasks" className="mt-5 inline-block text-sm text-brand-600">返回任务看板</Link></section>

  const currentRun = runs[0]
  const status = currentRun?.status || task.status || '待执行'
  const review = String(task.taskType || task.type).toUpperCase() === 'REVIEW' || task.type === 'review'
  const approval = readApprovalState(currentRun)
  const deliverables = task.deliverables || fallbackArtifacts.data || []
  const steps = runDetail?.steps || []
  return <section className="max-w-6xl space-y-5"><header className="flex flex-wrap items-start justify-between gap-4"><div><Link to="/tasks" className="text-sm text-slate-500 hover:text-brand-600"><i className="fas fa-arrow-left mr-2" />任务中心</Link><h1 className="mt-3 text-2xl font-semibold text-ink-900">{task.name}</h1><p className="mt-2 text-sm text-slate-500">{task.goal || task.desc || task.description || '任务执行生命周期详情'}</p></div><div className="flex flex-wrap justify-end gap-2"><button disabled={!!action} onClick={() => operate('run', () => runTask(taskId))} className="rounded-lg bg-brand-500 px-3 py-2 text-sm font-medium text-white disabled:bg-slate-300"><i className="fas fa-play mr-1" />立即执行</button>{currentRun?.id && <button disabled={!!action} onClick={() => operate('retry', () => retryTask(taskId, currentRun.id))} className="rounded-lg border border-slate-200 px-3 py-2 text-sm text-slate-600"><i className="fas fa-rotate mr-1" />重试</button>}{review && currentRun?.status === 'WAITING_REVIEW' && <><button disabled={!!action} onClick={() => operate('approve', () => decideReview(taskId, currentRun.id, true))} className="rounded-lg bg-emerald-600 px-3 py-2 text-sm font-medium text-white">通过</button><button disabled={!!action} onClick={() => operate('reject', () => decideReview(taskId, currentRun.id, false, '用户驳回'))} className="rounded-lg border border-red-200 px-3 py-2 text-sm text-red-600">驳回</button></>}{approval && <span className={`rounded-full px-3 py-2 text-sm font-medium ${approval.state === 'PENDING' ? 'bg-amber-50 text-amber-700' : approval.state === 'REJECTED' ? 'bg-red-50 text-red-700' : 'bg-emerald-50 text-emerald-700'}`}>{approval.label}{approval.decisionId ? ` · 决策 #${approval.decisionId}` : ''}</span>}<span className="rounded-full bg-sky-50 px-3 py-2 text-sm font-medium text-sky-700">{status}</span></div></header>{message && <div className={`rounded-lg px-4 py-3 text-sm ${message === '操作成功' ? 'bg-emerald-50 text-emerald-700' : 'bg-red-50 text-red-700'}`}>{message}</div>}{approval && <div className={`rounded-lg border px-4 py-3 text-sm ${approval.state === 'PENDING' ? 'border-amber-100 bg-amber-50 text-amber-700' : approval.state === 'REJECTED' ? 'border-red-100 bg-red-50 text-red-700' : 'border-emerald-100 bg-emerald-50 text-emerald-700'}`}>{approval.state === 'PENDING' ? '交付物已被扣住：需在审批中心由人批准后才生效。' : approval.state === 'REJECTED' ? `审批驳回${approval.reason ? `：${approval.reason}` : '。'}` : '审批已通过，交付物已放行生效。'}</div>}<div className="grid gap-4 sm:grid-cols-4"><Info label="任务类型" value={task.taskType || (task.type === 'review' ? '审核任务' : '自动任务')} /><Info label="触发方式" value={task.triggerType || task.time || '手动执行'} /><Info label="执行主体" value={task.agentId || task.agent || '系统调度'} /><Info label="数据来源" value={source} /></div><div className="grid gap-6 xl:grid-cols-[1.1fr_0.9fr]"><Panel title="执行流程">{steps.length ? <div className="space-y-4">{steps.map((step, index) => { const name = step.name || `执行步骤 ${index + 1}`; const state = step.status || '—'; const output = step.errorMessage || step.outputPayload || ''; return <div key={step.id || `${name}-${index}`} className="flex gap-3"><div className={`flex h-7 w-7 shrink-0 items-center justify-center rounded-full text-xs ${['SUCCEEDED', 'SUCCESS', 'COMPLETED'].includes(state) ? 'bg-emerald-50 text-emerald-600' : state === 'FAILED' || state === 'REJECTED' ? 'bg-red-50 text-red-600' : 'bg-slate-100 text-slate-400'}`}>{index + 1}</div><div className="min-w-0 flex-1 border-b border-slate-100 pb-3"><p className="text-sm font-medium text-slate-700">{name}</p><p className="mt-1 text-xs text-slate-400">{state}</p>{output && <p className="mt-2 whitespace-pre-wrap break-words rounded-lg bg-slate-50 p-2 text-xs text-slate-500">{output}</p>}</div></div>})}</div> : <Empty text={currentRun ? '暂无执行步骤' : '任务尚未执行'} />}</Panel><Panel title="业务交付物">{deliverables.length ? deliverables.slice(0, 6).map((item) => { const uri = item.resourceUri || item.resource_uri || item.url || item.fileUrl || ''; return <div key={item.id || item.artifactId || item.name} className="flex items-start gap-3 border-b border-slate-100 py-3 last:border-0"><div className="flex h-9 w-9 shrink-0 items-center justify-center rounded-lg bg-slate-100 text-slate-500"><i className={`fas ${item.icon || 'fa-file-lines'}`} /></div><div className="min-w-0 flex-1"><p className="truncate text-sm font-medium text-slate-700">{item.name || item.title}</p><p className="text-xs text-slate-400">{item.type || '业务交付物'} · {item.status || '已生成'}</p><div className="mt-2 flex flex-wrap gap-2">{uri ? <><a href={uri} target="_blank" rel="noreferrer" className="text-xs font-medium text-brand-600 hover:text-brand-700"><i className="fas fa-arrow-up-right-from-square mr-1" />打开</a><a href={uri} download className="text-xs font-medium text-slate-500 hover:text-slate-700"><i className="fas fa-download mr-1" />下载</a></> : <span className="text-xs text-slate-400">生成物地址待回写</span>}</div></div></div> }) : <Empty text="任务尚未生成交付物" />}<Link to="/tasks/deliverables" className="mt-4 inline-block text-sm font-medium text-brand-600">查看全部交付物 <i className="fas fa-arrow-right ml-1" /></Link></Panel></div><Panel title="执行记录"><div className="space-y-2">{runs.length ? runs.map((run) => <div key={run.id} className="flex items-center justify-between rounded-lg bg-slate-50 px-3 py-2 text-xs"><span className="font-mono text-slate-500">{run.id}</span><span className="text-slate-600">{run.status || 'UNKNOWN'}</span>{run.status === 'PENDING' && <button onClick={() => operate('cancel', () => cancelTaskRun(taskId, run.id))} className="text-red-600">取消</button>}</div>) : <p className="text-sm text-slate-400">暂无运行记录。</p>}</div></Panel></section>
}

function Panel({ title, children }) { return <div className="rounded-xl border border-slate-200 bg-white p-5"><h2 className="mb-4 font-semibold text-slate-800">{title}</h2>{children}</div> }
function Info({ label, value }) { return <div className="rounded-xl border border-slate-200 bg-white p-4"><p className="text-xs text-slate-400">{label}</p><p className="mt-2 truncate text-sm font-medium text-slate-700">{value}</p></div> }
