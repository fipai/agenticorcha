import { Link } from 'react-router-dom'
import { useEffect, useState } from 'react'
import { taskApi } from '../../services/taskApi'
import { STATUS_LABELS } from './taskTypes'

const cards = [
  ['PENDING', '待执行', 'text-amber-600'],
  ['RUNNING', '执行中', 'text-blue-600'],
  ['SUCCEEDED', '已完成', 'text-emerald-600'],
  ['FAILED', '异常', 'text-rose-600'],
]

export default function TaskDashboard() {
  const [tasks, setTasks] = useState([])
  const [error, setError] = useState('')

  useEffect(() => {
    taskApi.list().then(setTasks).catch((e) => setError(e.message))
  }, [])

  const runs = tasks.flatMap((task) => task.recentRuns || [])
  const count = (status) => runs.filter((run) => run.status === status).length

  return (
    <div className="space-y-6">
      <div className="flex items-start justify-between">
        <div><p className="text-sm text-slate-500">AgenticOrcha</p><h1 className="text-2xl font-semibold text-slate-900">任务中心</h1><p className="mt-1 text-sm text-slate-500">定义目标，选择智能体，主动执行并交付业务结果。</p></div>
        <Link to="/tasks/new" className="rounded-md bg-brand-600 px-4 py-2 text-sm font-medium text-white hover:bg-brand-700">创建任务</Link>
      </div>
      {error && <div className="rounded-md bg-rose-50 p-3 text-sm text-rose-700">加载失败：{error}</div>}
      <div className="grid grid-cols-2 gap-4 xl:grid-cols-4">
        {cards.map(([status, label, color]) => <div key={status} className="rounded-lg border border-slate-200 bg-white p-4"><p className="text-sm text-slate-500">{label}</p><strong className={`mt-2 block text-3xl ${color}`}>{count(status)}</strong></div>)}
      </div>
      <section className="rounded-lg border border-slate-200 bg-white">
        <div className="flex items-center justify-between border-b border-slate-100 px-5 py-4"><h2 className="font-medium text-slate-900">最近任务</h2><Link className="text-sm text-brand-700" to="/tasks/list">查看全部</Link></div>
        {tasks.length === 0 ? <p className="p-8 text-center text-sm text-slate-500">还没有任务，创建第一个主动执行任务。</p> : <div className="divide-y divide-slate-100">{tasks.slice(0, 8).map((task) => <Link key={task.id} to={`/tasks/${task.id}`} className="flex items-center justify-between px-5 py-4 hover:bg-slate-50"><div><p className="font-medium text-slate-900">{task.name}</p><p className="mt-1 max-w-2xl truncate text-sm text-slate-500">{task.goal}</p></div><span className="text-sm text-slate-500">{STATUS_LABELS[task.status] || task.status}</span></Link>)}</div>}
      </section>
    </div>
  )
}
