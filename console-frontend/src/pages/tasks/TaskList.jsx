import { Link } from 'react-router-dom'
import { useEffect, useState } from 'react'
import { taskApi } from '../../services/taskApi'
import { TASK_TYPES, STATUS_LABELS, labelOf } from './taskTypes'

export default function TaskList() {
  const [tasks, setTasks] = useState([])
  const [status, setStatus] = useState('')
  useEffect(() => { taskApi.list().then(setTasks).catch(() => setTasks([])) }, [])
  const filtered = status ? tasks.filter((task) => task.status === status) : tasks
  return <div className="space-y-5"><div className="flex items-center justify-between"><div><h1 className="text-2xl font-semibold text-slate-900">任务列表</h1><p className="mt-1 text-sm text-slate-500">查看任务定义、绑定智能体和最近运行状态。</p></div><Link to="/tasks/new" className="rounded-md bg-brand-600 px-4 py-2 text-sm font-medium text-white">创建任务</Link></div><div className="flex gap-3"><select value={status} onChange={(e) => setStatus(e.target.value)} className="rounded-md border border-slate-300 bg-white px-3 py-2 text-sm"><option value="">全部状态</option>{Object.entries(STATUS_LABELS).map(([key, value]) => <option key={key} value={key}>{value}</option>)}</select></div><div className="overflow-hidden rounded-lg border border-slate-200 bg-white"><table className="min-w-full text-left text-sm"><thead className="bg-slate-50 text-slate-500"><tr><th className="px-5 py-3">任务名称</th><th className="px-5 py-3">类型</th><th className="px-5 py-3">智能体</th><th className="px-5 py-3">状态</th><th className="px-5 py-3">操作</th></tr></thead><tbody className="divide-y divide-slate-100">{filtered.map((task) => <tr key={task.id}><td className="px-5 py-4"><Link className="font-medium text-brand-700" to={`/tasks/${task.id}`}>{task.name}</Link><p className="mt-1 max-w-md truncate text-xs text-slate-500">{task.goal}</p></td><td className="px-5 py-4">{labelOf(TASK_TYPES, task.taskType)}</td><td className="px-5 py-4 text-slate-600">{task.agentId}</td><td className="px-5 py-4">{STATUS_LABELS[task.status] || task.status}</td><td className="px-5 py-4"><Link className="text-brand-700" to={`/tasks/${task.id}`}>详情</Link></td></tr>)}</tbody></table>{filtered.length === 0 && <p className="p-8 text-center text-sm text-slate-500">暂无任务。</p>}</div></div>
}
