import { useState } from 'react'
import DemoDataChip from '../components/common/DemoDataChip'
import { Loading, Empty, Error } from '../components/common/Loading'
import { useResources } from '../hooks/useData'

const tabs = [
  { key: 'kb', label: '知识库' },
  { key: 'ds', label: '数据集' },
  { key: 'metric', label: '指标库' },
]

function ResourcesPage() {
  const [activeTab, setActiveTab] = useState('kb')
  const [search, setSearch] = useState('')
  const { data: resources, loading, error, refetch } = useResources(activeTab)

  const filtered = resources?.filter((r) =>
    !search || r.title.includes(search) || r.meta.includes(search)
  ) || []

  if (loading) return <Loading text="加载资源列表..." />

  if (error) return <Error message={error.message} onRetry={refetch} />

  return (
    <div>
      <h2 className="text-xl font-bold mb-4">📚 资源</h2>

      {/* Tab + Search */}
      <div className="flex items-center justify-between flex-wrap gap-4 mb-6">
        <div className="flex gap-1 border-b border-slate-200">
          {tabs.map((tab) => (
            <button
              key={tab.key}
              onClick={() => setActiveTab(tab.key)}
              className={`px-5 py-2 font-medium transition-colors ${
                activeTab === tab.key
                  ? 'text-primary border-b-2 border-primary -mb-px'
                  : 'text-slate-500 hover:text-slate-700'
              }`}
            >
              {tab.label}
            </button>
          ))}
        </div>
        <div className="relative">
          <i className="fas fa-search absolute left-3 top-1/2 -translate-y-1/2 text-slate-400 text-sm" />
          <input
            type="text"
            placeholder="搜索资源..."
            className="pl-9 pr-4 py-2 border border-slate-200 rounded-md text-sm outline-none focus:border-primary w-48"
            value={search}
            onChange={(e) => setSearch(e.target.value)}
          />
        </div>
      </div>

      {/* Grid */}
      {filtered.length > 0 ? (
        <div className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-3 xl:grid-cols-4 gap-4">
          {filtered.map((r) => (
            <div
              key={r.id}
              className="bg-white border border-slate-200 rounded-xl p-4 hover:border-primary-border hover:shadow-md transition-all cursor-pointer"
            >
              <div className="font-semibold mb-1 flex items-center gap-2">
                {r.title}
                {r.dataSource === 'DEMO' && <DemoDataChip />}
              </div>
              <div className="text-sm text-slate-500">{r.meta}</div>
            </div>
          ))}
        </div>
      ) : (
        <Empty text="没有找到匹配的资源" />
      )}
    </div>
  )
}

export default ResourcesPage
