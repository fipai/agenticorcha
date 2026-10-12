import { useState } from 'react'
import CustomSelect from '../components/common/CustomSelect'
import { Loading, Empty, Error } from '../components/common/Loading'
import { useTasks } from '../hooks/useData'
import { Link } from 'react-router-dom'

const typeOptions = [
  { value: '', label: '全部类型' },
  { value: 'auto', label: '自动任务' },
  { value: 'review', label: '审核任务' },
]

const statusBadgeStyles = {
  '启用': 'bg-emerald-50 text-emerald-600',
  '待执行': 'bg-blue-50 text-blue-600',
  '已暂停': 'bg-slate-100 text-slate-500',
  '待审核': 'bg-amber-50 text-amber-600',
  '处理中': 'bg-blue-50 text-blue-600',
  '已通过': 'bg-emerald-50 text-emerald-600',
}

function TasksPage({ initialType = '' }) {
  const [type, setType] = useState(initialType)
  const [search, setSearch] = useState('')
  const { data: tasks, loading, error, refetch } = useTasks()

  const filtered = tasks?.filter((t) => {
    const matchType = !type || t.type === type
    const matchSearch = !search || t.name.includes(search) || t.desc.includes(search)
    return matchType && matchSearch
  }) || []

  if (loading) return <Loading text="加载任务列表..." />

  if (error) return <Error message={error.message} onRetry={refetch} />

  const autoTasks = filtered.filter((t) => t.type === 'auto')
  const reviewTasks = filtered.filter((t) => t.type === 'review')

  return (
    <div>
      <h2 className="text-xl font-bold mb-4">⏰ 任务</h2>

      {/* 筛选栏 */}
      <div className="flex flex-wrap items-center gap-3 mb-6">
        <CustomSelect
          options={typeOptions}
          value={type}
          onChange={setType}
        />
        <div className="relative flex-1 min-w-48">
          <i className="fas fa-search absolute left-3 top-1/2 -translate-y-1/2 text-slate-400 text-sm" />
          <input
            type="text"
            placeholder="搜索任务..."
            className="w-full pl-9 pr-4 py-2 border border-slate-200 rounded-md text-sm outline-none focus:border-primary"
            value={search}
            onChange={(e) => setSearch(e.target.value)}
          />
        </div>
      </div>

      {filtered.length === 0 ? (
        <Empty text="没有找到匹配的任务" />
      ) : (
        <>
          {/* 自动任务 */}
          {autoTasks.length > 0 && (
            <div className="mb-8">
              <h3 className="font-semibold mb-3 flex items-center gap-2">
                <i className="fas fa-robot text-primary" />
                自动任务
              </h3>
              <div className="space-y-3">
                {autoTasks.map((t) => (
                  <TaskItem key={t.id} task={t} icon="fa-clock" iconBg="bg-blue-100" iconColor="text-blue-600" />
                ))}
              </div>
            </div>
          )}

          {/* 审核任务 */}
          {reviewTasks.length > 0 && (
            <div>
              <h3 className="font-semibold mb-3 flex items-center gap-2">
                <i className="fas fa-user-check text-primary" />
                审核任务
              </h3>
              <div className="space-y-3">
                {reviewTasks.map((t) => (
                  <TaskItem key={t.id} task={t} icon="fa-clipboard-list" iconBg="bg-amber-100" iconColor="text-amber-600" />
                ))}
              </div>
            </div>
          )}
        </>
      )}
    </div>
  )
}

function TaskItem({ task, icon, iconBg, iconColor }) {
  return (
    <Link to={`/tasks/${task.id}`} className="flex items-center gap-4 p-4 bg-white border border-slate-200 rounded-xl hover:border-primary-border hover:shadow-md transition-all">
      <div className={`w-10 h-10 rounded-lg ${iconBg} flex items-center justify-center shrink-0`}>
        <i className={`fas ${icon} ${iconColor}`} />
      </div>
      <div className="flex-1 min-w-0">
        <div className="font-medium">{task.name}</div>
        <div className="text-sm text-slate-500">{task.desc}</div>
      </div>
      <span className={`text-xs px-2 py-1 rounded-full font-medium ${statusBadgeStyles[task.status] || 'bg-slate-100 text-slate-500'}`}>
        {task.status}
      </span>
      <div className="text-xs text-slate-400">
        <i className="far fa-calendar-alt mr-1" />
        {task.time}
      </div>
    </Link>
  )
}

export default TasksPage
