import { useState } from 'react'
import { useNavigate } from 'react-router-dom'
import CustomSelect from '../components/common/CustomSelect'
import DemoDataChip from '../components/common/DemoDataChip'
import { Loading, Empty, Error } from '../components/common/Loading'
import { useSessions } from '../hooks/useData'

const timeOptions = [
  { value: '', label: '全部时间' },
  { value: 'today', label: '今天' },
  { value: 'week', label: '最近7天' },
  { value: 'month', label: '最近30天' },
]

function SessionsPage() {
  const navigate = useNavigate()
  const [timeFilter, setTimeFilter] = useState('')
  const [search, setSearch] = useState('')
  const { data: sessions, loading, error, refetch } = useSessions()

  const filtered = sessions?.filter((s) => {
    const matchSearch = !search || (s.title || '').includes(search) || (s.agent || '').includes(search)
    return matchSearch
  }) || []

  if (loading) return <Loading text="加载历史对话..." />

  if (error) return <Error message={error.message} onRetry={refetch} />

  return (
    <div>
      <h2 className="text-xl font-bold mb-4">💬 历史对话</h2>

      {/* 筛选栏 */}
      <div className="flex flex-wrap items-center gap-3 mb-6">
        <CustomSelect
          options={timeOptions}
          value={timeFilter}
          onChange={setTimeFilter}
        />
        <div className="relative flex-1 min-w-48">
          <i className="fas fa-search absolute left-3 top-1/2 -translate-y-1/2 text-slate-400 text-sm" />
          <input
            type="text"
            placeholder="搜索对话..."
            className="w-full pl-9 pr-4 py-2 border border-slate-200 rounded-md text-sm outline-none focus:border-primary"
            value={search}
            onChange={(e) => setSearch(e.target.value)}
          />
        </div>
      </div>

      {/* 列表 */}
      {filtered.length > 0 ? (
        <div className="space-y-3">
          {filtered.map((s) => (
            <div
              key={s.id}
              onClick={() => {
                const agentId = s.agent_id ?? s.agentId
                navigate(agentId ? `/chat/${s.id}?agentId=${encodeURIComponent(agentId)}` : `/chat/${s.id}`)
              }}
              className="flex items-center gap-4 p-4 bg-white border border-slate-200 rounded-xl hover:border-primary-border hover:shadow-md transition-all cursor-pointer"
            >
              <div className="w-10 h-10 rounded-lg bg-slate-100 flex items-center justify-center shrink-0">
                <i className="fas fa-comment text-slate-500" />
              </div>
              <div className="flex-1 min-w-0">
                <div className="font-medium flex items-center gap-2">
                  {s.title}
                  {s.dataSource === 'DEMO' && <DemoDataChip />}
                </div>
                <div className="text-sm text-slate-500">{s.agent} · {s.time}</div>
              </div>
              <span
                className={`text-xs px-2 py-1 rounded-full font-medium ${
                  s.status === 'completed'
                    ? 'bg-emerald-50 text-emerald-600'
                    : 'bg-amber-50 text-amber-600'
                }`}
              >
                {s.status === 'completed' ? '已完成' : '进行中'}
              </span>
              <div className="text-xs text-slate-400">
                <i className="far fa-clock mr-1" />
                {s.time}
              </div>
            </div>
          ))}
        </div>
      ) : (
        <Empty text="没有找到匹配的对话" />
      )}
    </div>
  )
}

export default SessionsPage
