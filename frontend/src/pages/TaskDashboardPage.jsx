import { useEffect, useState } from 'react'
import { Link } from 'react-router-dom'
import { useArtifacts, useTasks } from '../hooks/useData'
import { Loading } from '../components/common/Loading'
import { listTaskCenterTasks } from '../services/taskCenterService'

const cardStyles = {
  pending: 'bg-sky-50 text-sky-700',
  running: 'bg-amber-50 text-amber-700',
  completed: 'bg-emerald-50 text-emerald-700',
  failed: 'bg-red-50 text-red-700',
}

function normalizeStatus(task) {
  const latestRunStatus = Array.isArray(task.recentRuns) && task.recentRuns.length ? task.recentRuns[0].status : ''
  const value = String(latestRunStatus || task.status || '').toUpperCase()
  if (['FAILED', 'ERROR', 'TIMED_OUT', 'CANCELED', '失败', '异常'].includes(value) || value.includes('失败') || value.includes('异常')) return 'failed'
  if (['RUNNING', 'WAITING_REVIEW', '处理中', '执行中', '待审核'].includes(value) || value.includes('处理') || value.includes('执行')) return 'running'
  if (['SUCCEEDED', 'SUCCESS', 'COMPLETED', '通过', '已完成'].includes(value) || value.includes('完成') || value.includes('通过') || value.includes('SUCCESS')) return 'completed'
  return 'pending'
}

function TaskDashboardPage() {
  const legacyTasksState = useTasks()
  const artifactsState = useArtifacts()
  const [tasks, setTasks] = useState([])
  const [loadingTasks, setLoadingTasks] = useState(true)
  const [taskSource, setTaskSource] = useState('control-plane')

  useEffect(() => {
    listTaskCenterTasks().then((items) => { setTasks(items); setTaskSource('control-plane') }).catch(() => { setTasks(legacyTasksState.data || []); setTaskSource('legacy') }).finally(() => setLoadingTasks(false))
  }, [])

  useEffect(() => {
    if (taskSource === 'legacy' && !legacyTasksState.loading && legacyTasksState.data?.length) setTasks(legacyTasksState.data)
  }, [taskSource, legacyTasksState.loading, legacyTasksState.data])

  const artifacts = artifactsState.data || []
  const taskDeliverables = tasks.flatMap((task) => (task.deliverables || []).map((item) => ({ ...item, title: item.title || item.name, taskId: task.id })))
  const allArtifacts = taskDeliverables.length ? taskDeliverables : artifacts
  const loading = loadingTasks || artifactsState.loading

  if (loading) return <Loading text="加载任务看板..." />

  const stats = tasks.reduce((result, task) => {
    result[normalizeStatus(task)] += 1
    return result
  }, { pending: 0, running: 0, completed: 0, failed: 0 })
  const running = tasks.filter((task) => normalizeStatus(task) === 'running').slice(0, 5)
  const upcoming = tasks.filter((task) => normalizeStatus(task) === 'pending').slice(0, 5)
  const attention = tasks.filter((task) => normalizeStatus(task) === 'failed' || (['REVIEW', 'review'].includes(task.taskType || task.type) && task.recentRuns?.some((run) => String(run.status).toUpperCase() === 'WAITING_REVIEW'))).slice(0, 5)
  const automationRate = tasks.length ? Math.round((tasks.filter((task) => task.taskType !== 'REVIEW' && task.type !== 'review').length / tasks.length) * 100) : 0

  return (
    <section className="max-w-7xl space-y-6">
      <div className="flex flex-wrap items-start justify-between gap-4">
        <div><p className="text-xs font-semibold uppercase tracking-[0.16em] text-brand-600">任务中心</p><h1 className="mt-1 text-2xl font-semibold text-ink-900">任务看板</h1><p className="mt-2 text-sm text-slate-500">任务由智能体主动执行，结果以业务交付物回到你的工作台。</p></div>
        <Link to="/tasks/create" className="rounded-lg bg-brand-500 px-4 py-2 text-sm font-medium text-white hover:bg-brand-600"><i className="fas fa-plus mr-2" />创建任务</Link>
      </div>

      <div className="grid gap-4 sm:grid-cols-2 xl:grid-cols-4">
        {[['待执行', stats.pending, 'pending', 'fa-clock'], ['执行中', stats.running, 'running', 'fa-spinner'], ['已完成', stats.completed, 'completed', 'fa-circle-check'], ['异常', stats.failed, 'failed', 'fa-triangle-exclamation']].map(([label, value, tone, icon]) => <div key={tone} className="rounded-xl border border-slate-200 bg-white p-5"><div className="flex items-center justify-between"><span className="text-sm text-slate-500">{label}</span><span className={`flex h-8 w-8 items-center justify-center rounded-lg ${cardStyles[tone]}`}><i className={`fas ${icon}`} /></span></div><p className="mt-3 text-3xl font-semibold text-slate-800">{value}</p></div>)}
      </div>

      <div className="grid gap-6 xl:grid-cols-2">
        <TaskSection title="正在执行" icon="fa-bolt" tasks={running} empty="当前没有执行中的任务" />
        <TaskSection title="即将执行" icon="fa-clock" tasks={upcoming} empty="暂无待执行任务" />
      </div>

      <div className="grid gap-6 xl:grid-cols-[1.3fr_0.7fr]">
        <TaskSection title="需要关注" icon="fa-triangle-exclamation" tasks={attention} empty="暂无需要关注的任务" attention />
        <div className="rounded-xl border border-slate-200 bg-white p-5"><div className="flex items-center justify-between"><h2 className="font-semibold text-slate-800">业务交付物</h2><Link to="/tasks/deliverables" className="text-xs font-medium text-brand-600">查看全部</Link></div><div className="mt-4 space-y-3">{allArtifacts.slice(0, 4).map((artifact) => <div key={artifact.id || artifact.title} className="flex items-center gap-3"><div className="flex h-9 w-9 items-center justify-center rounded-lg bg-slate-100 text-slate-500"><i className={`fas ${artifact.icon || 'fa-file'}`} /></div><div className="min-w-0"><p className="truncate text-sm font-medium text-slate-700">{artifact.title || artifact.name}</p><p className="text-xs text-slate-400">{artifact.type || '业务交付物'}</p></div></div>)}{allArtifacts.length === 0 && <p className="py-4 text-sm text-slate-400">暂无交付物</p>}</div></div>
      </div>

      <div className="rounded-xl border border-slate-200 bg-white p-5"><div className="flex items-center justify-between"><div><h2 className="font-semibold text-slate-800">本周自动化率</h2><p className="mt-1 text-xs text-slate-400">由智能体自动完成的任务占比</p></div><span className="text-2xl font-semibold text-brand-600">{automationRate}%</span></div><div className="mt-4 h-2 overflow-hidden rounded-full bg-slate-100"><div className="h-full rounded-full bg-brand-500 transition-all" style={{ width: `${automationRate}%` }} /></div></div>
    </section>
  )
}

function TaskSection({ title, icon, tasks, empty, attention = false }) {
  return <div className="rounded-xl border border-slate-200 bg-white p-5"><div className="flex items-center justify-between"><h2 className="font-semibold text-slate-800"><i className={`fas ${icon} mr-2 text-brand-500`} />{title}</h2><Link to="/tasks/list" className="text-xs font-medium text-brand-600">查看全部</Link></div><div className="mt-4 space-y-3">{tasks.length ? tasks.map((task) => <Link to={`/tasks/${task.id}`} key={task.id} className={`flex items-center gap-3 rounded-lg border p-3 ${attention ? 'border-amber-100 bg-amber-50/40' : 'border-slate-100'} hover:border-brand-200`}><div className="min-w-0 flex-1"><p className="truncate text-sm font-medium text-slate-700">{task.name || task.title}</p><p className="mt-1 truncate text-xs text-slate-400">{task.desc || task.description || task.time || '由系统调度'}</p></div><span className={`shrink-0 rounded-full px-2 py-1 text-xs ${attention ? 'bg-amber-100 text-amber-700' : 'bg-slate-100 text-slate-500'}`}>{task.status || '待执行'}</span></Link>) : <p className="py-5 text-sm text-slate-400">{empty}</p>}</div></div>
}

export default TaskDashboardPage
