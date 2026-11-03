import { useState } from 'react'
import CustomSelect from '../components/common/CustomSelect'
import DemoDataChip from '../components/common/DemoDataChip'
import { Loading, Empty, Error } from '../components/common/Loading'
import { useArtifacts } from '../hooks/useData'

const typeOptions = [
  { value: '', label: '全部类型' },
  { value: '文档', label: '文档' },
  { value: '报表', label: '报表' },
  { value: '看板', label: '看板' },
]

function ArtifactsPage() {
  const [type, setType] = useState('')
  const [search, setSearch] = useState('')
  const { data: artifacts, loading, error, refetch } = useArtifacts()

  const filtered = artifacts?.filter((a) => {
    const matchType = !type || a.type === type
    const matchSearch = !search || a.title.includes(search)
    return matchType && matchSearch
  }) || []

  if (loading) return <Loading text="加载产出物列表..." />

  if (error) return <Error message={error.message} onRetry={refetch} />

  return (
    <div>
      <h2 className="text-xl font-bold mb-4">📄 产出物</h2>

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
            placeholder="搜索产出物..."
            className="w-full pl-9 pr-4 py-2 border border-slate-200 rounded-md text-sm outline-none focus:border-primary"
            value={search}
            onChange={(e) => setSearch(e.target.value)}
          />
        </div>
      </div>

      {/* 列表 */}
      {filtered.length > 0 ? (
        <div className="space-y-3">
          {filtered.map((a) => (
            <div
              key={a.id}
              className="flex items-center gap-4 p-4 bg-white border border-slate-200 rounded-xl hover:border-primary-border hover:shadow-md transition-all cursor-pointer"
            >
              <div
                className="w-10 h-10 rounded-lg flex items-center justify-center shrink-0"
                style={{ backgroundColor: `${a.color}15` }}
              >
                <i className={`fas ${a.icon}`} style={{ color: a.color }} />
              </div>
              <div className="flex-1 min-w-0">
                <div className="font-medium flex items-center gap-2">
                  {a.title}
                  {a.dataSource === 'DEMO' && <DemoDataChip />}
                </div>
                <div className="text-sm text-slate-500">{a.type}</div>
              </div>
              <div className="text-xs text-slate-400">
                <i className="far fa-clock mr-1" />
                {a.time}
              </div>
            </div>
          ))}
        </div>
      ) : (
        <Empty text="没有找到匹配的产出物" />
      )}
    </div>
  )
}

export default ArtifactsPage
