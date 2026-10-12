import { Link, useParams } from 'react-router-dom'
import { useArtifacts, useTasks } from '../hooks/useData'
import { Loading, Empty } from '../components/common/Loading'

function TaskDetailPage() {
  const { taskId } = useParams()
  const tasksState = useTasks()
  const artifactsState = useArtifacts()
  if (tasksState.loading || artifactsState.loading) return <Loading text="加载任务详情..." />

  const task = (tasksState.data || []).find((item) => String(item.id) === String(taskId))
  const artifacts = artifactsState.data || []
  if (!task) return <section className="rounded-xl border border-slate-200 bg-white p-8"><h1 className="text-xl font-semibold text-slate-800">任务不存在</h1><p className="mt-2 text-sm text-slate-500">任务可能已被删除，或者当前接口还没有返回该任务。</p><Link to="/tasks" className="mt-5 inline-block text-sm font-medium text-brand-600">返回任务看板</Link></section>

  const status = task.status || '待执行'
  const steps = ['加载任务配置', `准备${task.type === 'review' ? '审核' : '执行'}上下文`, '调用智能体和技能', '生成业务交付物']
  return <section className="max-w-6xl space-y-5"><div className="flex items-start justify-between"><div><Link to="/tasks" className="text-sm text-slate-500 hover:text-brand-600"><i className="fas fa-arrow-left mr-2" />任务中心</Link><h1 className="mt-3 text-2xl font-semibold text-ink-900">{task.name}</h1><p className="mt-2 text-sm text-slate-500">{task.desc || task.description || '任务执行生命周期详情'}</p></div><span className="rounded-full bg-sky-50 px-3 py-1.5 text-sm font-medium text-sky-700">{status}</span></div><div className="grid gap-4 sm:grid-cols-3"><Info label="任务类型" value={task.type === 'review' ? '审核任务' : '自动任务'} /><Info label="触发方式" value={task.time || '手动执行'} /><Info label="执行主体" value={task.agent || '系统调度'} /></div><div className="grid gap-6 xl:grid-cols-[1.1fr_0.9fr]"><div className="rounded-xl border border-slate-200 bg-white p-5"><h2 className="font-semibold text-slate-800">执行流程</h2><div className="mt-5 space-y-4">{steps.map((step, index) => <div key={step} className="flex items-start gap-3"><div className={`flex h-7 w-7 shrink-0 items-center justify-center rounded-full text-xs font-semibold ${index === steps.length - 1 && status !== '已完成' ? 'bg-slate-100 text-slate-400' : 'bg-emerald-50 text-emerald-600'}`}>{index + 1}</div><div className="flex-1 border-b border-slate-100 pb-4"><p className="text-sm font-medium text-slate-700">{step}</p><p className="mt-1 text-xs text-slate-400">{index < 2 ? '已完成' : index === 2 && status !== '待执行' ? '已完成' : '等待执行'}</p></div></div>)}</div></div><div className="rounded-xl border border-slate-200 bg-white p-5"><h2 className="font-semibold text-slate-800">业务交付物</h2><div className="mt-4">{artifacts.length ? artifacts.slice(0, 5).map((item) => <div key={item.id} className="flex items-center gap-3 border-b border-slate-100 py-3 last:border-0"><div className="flex h-9 w-9 items-center justify-center rounded-lg bg-slate-100 text-slate-500"><i className={`fas ${item.icon || 'fa-file'}`} /></div><div className="min-w-0"><p className="truncate text-sm font-medium text-slate-700">{item.title || item.name}</p><p className="text-xs text-slate-400">{item.type || '业务交付物'}</p></div></div>) : <Empty text="任务尚未生成交付物" />}</div><Link to="/tasks/deliverables" className="mt-4 inline-block text-sm font-medium text-brand-600">查看全部交付物 <i className="fas fa-arrow-right ml-1" /></Link></div></div><div className="rounded-xl border border-slate-200 bg-white p-5"><h2 className="font-semibold text-slate-800">执行日志</h2><p className="mt-3 font-mono text-xs text-slate-400">任务日志将在 RuntimeEngine 接入后显示完整调用链。</p></div></section>
}

function Info({ label, value }) { return <div className="rounded-xl border border-slate-200 bg-white p-4"><p className="text-xs text-slate-400">{label}</p><p className="mt-2 text-sm font-medium text-slate-700">{value}</p></div> }

export default TaskDetailPage
