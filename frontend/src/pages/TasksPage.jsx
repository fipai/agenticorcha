import { useEffect, useMemo, useState } from 'react'
import { Link } from 'react-router-dom'
import { Loading, Empty } from '../components/common/Loading'
import { useTasks } from '../hooks/useData'
import { listTaskCenterTasks } from '../services/taskCenterService'

const typeOptions = [['', '全部类型'], ['GENERATION', '内容生成'], ['ANALYSIS', '分析任务'], ['EXECUTION', '执行任务'], ['SYNC', '数据同步'], ['REVIEW', '审核任务']]
const typeLabels = Object.fromEntries(typeOptions)
const typeIcons = { GENERATION: ['fa-file-lines', 'bg-violet-50', 'text-violet-600'], ANALYSIS: ['fa-chart-line', 'bg-blue-50', 'text-blue-600'], EXECUTION: ['fa-bolt', 'bg-amber-50', 'text-amber-600'], SYNC: ['fa-arrows-rotate', 'bg-sky-50', 'text-sky-600'], REVIEW: ['fa-user-check', 'bg-emerald-50', 'text-emerald-600'] }

function normalize(task) {
  const taskType = String(task.taskType || (task.type === 'review' ? 'REVIEW' : 'GENERATION')).toUpperCase()
  const latestRun = Array.isArray(task.recentRuns) && task.recentRuns.length ? task.recentRuns[0] : null
  return { ...task, taskType, description: task.goal || task.desc || task.description || '由系统调度执行', displayStatus: latestRun?.status || task.status || 'PENDING', displayTime: latestRun?.completedAt || latestRun?.startedAt || task.updatedAt || task.createdAt || task.time || '' }
}

function isWaitingReview(task) {
  if (String(task.displayStatus).toUpperCase() === 'WAITING_REVIEW' || task.displayStatus === '待审核') return true
  return task.recentRuns?.some((run) => String(run.status).toUpperCase() === 'WAITING_REVIEW')
}

function TasksPage({ initialType = '' }) {
  const legacy = useTasks()
  const [tasks, setTasks] = useState([])
  const [loading, setLoading] = useState(true)
  const [error, setError] = useState('')
  const [taskSource, setTaskSource] = useState('control-plane')
  const [type, setType] = useState(initialType === 'review' ? 'REVIEW' : '')
  const [search, setSearch] = useState('')

  async function load() {
    setLoading(true); setError('')
    try { setTasks((await listTaskCenterTasks()).map(normalize)); setTaskSource('control-plane') } catch (e) { setTasks((legacy.data || []).map(normalize)); setTaskSource('legacy'); if (!legacy.data?.length && !legacy.loading) setError(e.message || '任务列表加载失败') } finally { setLoading(false) }
  }
  useEffect(() => { load() }, [])
  useEffect(() => { if (taskSource === 'legacy' && !legacy.loading && legacy.data?.length) setTasks(legacy.data.map(normalize)) }, [taskSource, legacy.loading, legacy.data])

  const filtered = useMemo(() => tasks.filter((task) => (!type || task.taskType === type) && (initialType !== 'review' || isWaitingReview(task)) && (!search || `${task.name} ${task.description}`.toLowerCase().includes(search.toLowerCase()))), [tasks, type, search, initialType])

  if (loading && !tasks.length) return <Loading text="加载任务列表..." />
  if (error && !tasks.length) return <div className="rounded-lg border border-red-100 bg-red-50 px-4 py-3 text-sm text-red-700">{error}</div>

  return <section className="max-w-6xl space-y-5"><div className="flex flex-wrap items-start justify-between gap-4"><div><p className="text-xs font-semibold uppercase tracking-[0.16em] text-brand-600">任务中心</p><h1 className="mt-1 text-2xl font-semibold text-ink-900">{initialType === 'review' ? '待我审核' : '我的任务'}</h1><p className="mt-2 text-sm text-slate-500">所有任务由统一控制面管理，支持不同任务类型和业务交付结果。</p></div><div className="flex gap-2"><button onClick={load} className="rounded-lg border border-slate-200 px-3 py-2 text-sm text-slate-500 hover:bg-white"><i className="fas fa-rotate mr-1" />刷新</button><Link to="/tasks/create" className="rounded-lg bg-brand-500 px-4 py-2 text-sm font-medium text-white hover:bg-brand-600"><i className="fas fa-plus mr-2" />创建任务</Link></div></div><div className="flex flex-wrap items-center gap-3 rounded-xl border border-slate-200 bg-white p-4"><select value={type} onChange={(e) => setType(e.target.value)} className="rounded-lg border border-slate-200 px-3 py-2 text-sm">{typeOptions.map(([value, label]) => <option key={value} value={value}>{label}</option>)}</select><div className="relative min-w-64 flex-1"><i className="fas fa-search absolute left-3 top-1/2 -translate-y-1/2 text-sm text-slate-400" /><input value={search} onChange={(e) => setSearch(e.target.value)} placeholder="搜索任务名称或目标" className="w-full rounded-lg border border-slate-200 py-2 pl-9 pr-3 text-sm outline-none focus:border-brand-400" /></div><span className="text-xs text-slate-400">共 {filtered.length} 个任务</span></div>{filtered.length === 0 ? <Empty text="没有找到匹配的任务" /> : <div className="overflow-hidden rounded-xl border border-slate-200 bg-white"><table className="w-full text-left text-sm"><thead className="bg-slate-50 text-xs text-slate-500"><tr><th className="px-5 py-3 font-medium">任务</th><th className="px-5 py-3 font-medium">类型</th><th className="px-5 py-3 font-medium">状态</th><th className="px-5 py-3 font-medium">触发方式</th><th className="px-5 py-3 font-medium">更新时间</th><th className="px-5 py-3 text-right font-medium">操作</th></tr></thead><tbody className="divide-y divide-slate-100">{filtered.map((task) => { const [icon, bg, color] = typeIcons[task.taskType] || typeIcons.GENERATION; const displayStatus = String(task.displayStatus).toUpperCase(); return <tr key={task.id} className="hover:bg-slate-50"><td className="px-5 py-4"><div className="flex items-center gap-3"><span className={`flex h-9 w-9 items-center justify-center rounded-lg ${bg} ${color}`}><i className={`fas ${icon}`} /></span><div className="min-w-0"><p className="truncate font-medium text-slate-700">{task.name || '未命名任务'}</p><p className="max-w-md truncate text-xs text-slate-400">{task.description}</p></div></div></td><td className="px-5 py-4"><span className="rounded-full bg-slate-100 px-2 py-1 text-xs text-slate-600">{typeLabels[task.taskType] || task.taskType}</span></td><td className="px-5 py-4"><span className={`rounded-full px-2 py-1 text-xs ${['COMPLETED', 'SUCCESS', 'SUCCEEDED', '已完成'].includes(displayStatus) ? 'bg-emerald-50 text-emerald-700' : ['FAILED', 'ERROR', 'TIMED_OUT', 'CANCELED', '失败'].includes(displayStatus) ? 'bg-red-50 text-red-700' : displayStatus === 'WAITING_REVIEW' || task.displayStatus === '待审核' ? 'bg-amber-50 text-amber-700' : 'bg-sky-50 text-sky-700'}`}>{task.displayStatus}</span></td><td className="px-5 py-4 text-xs text-slate-500">{task.triggerType || 'MANUAL'}</td><td className="px-5 py-4 text-xs text-slate-500">{task.displayTime ? new Date(task.displayTime).toLocaleString() : '—'}</td><td className="px-5 py-4 text-right"><Link to={`/tasks/${task.id}`} className="text-sm font-medium text-brand-600 hover:text-brand-700">详情 <i className="fas fa-arrow-right ml-1 text-xs" /></Link></td></tr> })}</tbody></table></div>}</section>
}

export default TasksPage
