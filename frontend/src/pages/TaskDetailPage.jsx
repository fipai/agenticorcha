import { useEffect, useState } from 'react'
import { Link, useParams } from 'react-router-dom'
import { useArtifacts, useTasks } from '../hooks/useData'
import { getTaskCenterTask, listTaskRuns } from '../services/taskCenterService'
import { Loading, Empty } from '../components/common/Loading'

function TaskDetailPage() {
  const { taskId } = useParams()
  const fallbackTasks = useTasks()
  const fallbackArtifacts = useArtifacts()
  const [task, setTask] = useState(null)
  const [runs, setRuns] = useState([])
  const [loading, setLoading] = useState(true)
  const [source, setSource] = useState('兼容接口')

  useEffect(() => {
    let active = true
    async function load() {
      setLoading(true)
      try {
        const [detail, taskRuns] = await Promise.all([getTaskCenterTask(taskId), listTaskRuns(taskId)])
        if (active) { setTask(detail); setRuns(Array.isArray(taskRuns) ? taskRuns : taskRuns?.items || []); setSource('任务控制面') }
      } catch {
        if (active) {
          setTask((fallbackTasks.data || []).find((item) => String(item.id) === String(taskId)) || null)
          setRuns([])
        }
      } finally {
        if (active) setLoading(false)
      }
    }
    if (!fallbackTasks.loading) load()
    return () => { active = false }
  }, [taskId, fallbackTasks.loading])

  if (loading || fallbackArtifacts.loading) return <Loading text="加载任务详情..." />
  if (!task) return <section className="rounded-xl border border-slate-200 bg-white p-8"><h1 className="text-xl font-semibold text-slate-800">任务不存在</h1><p className="mt-2 text-sm text-slate-500">任务可能已被删除，或者当前账号没有访问权限。</p><Link to="/tasks" className="mt-5 inline-block text-sm font-medium text-brand-600">返回任务看板</Link></section>

  const taskType = task.taskType || (task.type === 'review' ? '审核任务' : '自动任务')
  const status = task.status || '待执行'
  const deliverables = task.deliverables || fallbackArtifacts.data || []
  const steps = runs[0]?.steps || ['加载任务配置', '准备执行上下文', '调用智能体和技能', '生成业务交付物']
  return <section className="max-w-6xl space-y-5"><div className="flex items-start justify-between"><div><Link to="/tasks" className="text-sm text-slate-500 hover:text-brand-600"><i className="fas fa-arrow-left mr-2" />任务中心</Link><h1 className="mt-3 text-2xl font-semibold text-ink-900">{task.name}</h1><p className="mt-2 text-sm text-slate-500">{task.goal || task.desc || task.description || '任务执行生命周期详情'}</p></div><span className="rounded-full bg-sky-50 px-3 py-1.5 text-sm font-medium text-sky-700">{status}</span></div><div className="grid gap-4 sm:grid-cols-4"><Info label="任务类型" value={taskType} /><Info label="触发方式" value={task.triggerType || task.time || '手动执行'} /><Info label="执行主体" value={task.agentId || task.agent || '系统调度'} /><Info label="数据来源" value={source} /></div><div className="grid gap-6 xl:grid-cols-[1.1fr_0.9fr]"><div className="rounded-xl border border-slate-200 bg-white p-5"><h2 className="font-semibold text-slate-800">执行流程</h2><div className="mt-5 space-y-4">{steps.map((step, index) => { const label = typeof step === 'string' ? step : step.name || step.stepName || `执行步骤 ${index + 1}`; const stepStatus = typeof step === 'string' ? (index < 2 && status !== '待执行' ? '已完成' : '等待执行') : step.status || '—'; return <div key={`${label}-${index}`} className="flex items-start gap-3"><div className={`flex h-7 w-7 shrink-0 items-center justify-center rounded-full text-xs font-semibold ${stepStatus.includes('完成') || stepStatus === 'SUCCESS' ? 'bg-emerald-50 text-emerald-600' : 'bg-slate-100 text-slate-400'}`}>{index + 1}</div><div className="flex-1 border-b border-slate-100 pb-4"><p className="text-sm font-medium text-slate-700">{label}</p><p className="mt-1 text-xs text-slate-400">{stepStatus}</p></div></div>})}</div></div><div className="rounded-xl border border-slate-200 bg-white p-5"><h2 className="font-semibold text-slate-800">业务交付物</h2><div className="mt-4">{deliverables.length ? deliverables.slice(0, 6).map((item) => <div key={item.id || item.artifactId || item.name} className="flex items-center gap-3 border-b border-slate-100 py-3 last:border-0"><div className="flex h-9 w-9 items-center justify-center rounded-lg bg-slate-100 text-slate-500"><i className={`fas ${item.icon || 'fa-file-lines'}`} /></div><div className="min-w-0"><p className="truncate text-sm font-medium text-slate-700">{item.name || item.title}</p><p className="text-xs text-slate-400">{item.type || '业务交付物'} · {item.status || '已生成'}</p></div></div>) : <Empty text="任务尚未生成交付物" />}</div><Link to="/tasks/deliverables" className="mt-4 inline-block text-sm font-medium text-brand-600">查看全部交付物 <i className="fas fa-arrow-right ml-1" /></Link></div></div><div className="rounded-xl border border-slate-200 bg-white p-5"><div className="flex items-center justify-between"><h2 className="font-semibold text-slate-800">执行记录</h2><span className="text-xs text-slate-400">{runs.length} 次运行</span></div>{runs.length ? <div className="mt-3 space-y-2">{runs.map((run) => <div key={run.id} className="flex items-center justify-between rounded-lg bg-slate-50 px-3 py-2 text-xs"><span className="font-mono text-slate-500">{run.id}</span><span className="text-slate-600">{run.status || 'UNKNOWN'}</span></div>)}</div> : <p className="mt-3 font-mono text-xs text-slate-400">暂无运行记录。</p>}</div></section>
}

function Info({ label, value }) { return <div className="rounded-xl border border-slate-200 bg-white p-4"><p className="text-xs text-slate-400">{label}</p><p className="mt-2 truncate text-sm font-medium text-slate-700">{value}</p></div> }

export default TaskDetailPage
