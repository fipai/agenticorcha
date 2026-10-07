import { useState } from 'react'
import { useNavigate } from 'react-router-dom'
import AgentCard from '../components/common/AgentCard'
import CustomSelect from '../components/common/CustomSelect'
import { Loading, Empty, Error } from '../components/common/Loading'
import { useAgents } from '../hooks/useData'

const categoryOptions = [
  { value: '', label: '全部分类' },
  { value: '数据分析', label: '数据分析' },
  { value: '内容生成', label: '内容生成' },
  { value: '客服', label: '客服' },
  { value: '运维', label: '运维' },
]

function AgentsPage() {
  const navigate = useNavigate()
  const [category, setCategory] = useState('')
  const [search, setSearch] = useState('')
  const { data: agents, loading, error, refetch } = useAgents()

  const filtered = agents?.filter((a) => {
    const matchCategory = !category || a.category === category
    const matchSearch = !search || (a.name || '').includes(search) || (a.description || a.desc || '').includes(search)
    return matchCategory && matchSearch
  }) || []

  if (loading) return <Loading text="加载智能体列表..." />

  if (error) return <Error message={error.message} onRetry={refetch} />

  return (
    <div>
      <h2 className="text-xl font-bold mb-4">🤖 智能体</h2>

      {/* 筛选栏 */}
      <div className="flex flex-wrap items-center gap-3 mb-6">
        <CustomSelect
          options={categoryOptions}
          value={category}
          onChange={setCategory}
        />
        <div className="relative flex-1 min-w-48">
          <i className="fas fa-search absolute left-3 top-1/2 -translate-y-1/2 text-slate-400 text-sm" />
          <input
            type="text"
            placeholder="搜索智能体..."
            className="w-full pl-9 pr-4 py-2 border border-slate-200 rounded-md text-sm outline-none focus:border-primary"
            value={search}
            onChange={(e) => setSearch(e.target.value)}
          />
        </div>
      </div>

      {/* 网格 */}
      {filtered.length > 0 ? (
        <div className="grid grid-cols-2 sm:grid-cols-3 md:grid-cols-4 lg:grid-cols-5 gap-4">
          {filtered.map((agent) => (
            <AgentCard
              key={agent.id ?? agent.agentId}
              agent={agent}
              showStatus
              onClick={() => navigate(`/?agentId=${encodeURIComponent(agent.id ?? agent.agentId)}`)}
            />
          ))}
        </div>
      ) : (
        <Empty text="没有找到匹配的智能体" />
      )}
    </div>
  )
}

export default AgentsPage
