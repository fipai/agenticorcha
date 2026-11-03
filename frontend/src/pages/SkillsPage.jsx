import { useState } from 'react'
import CustomSelect from '../components/common/CustomSelect'
import DemoDataChip from '../components/common/DemoDataChip'
import { Loading, Empty, Error } from '../components/common/Loading'
import { useSkills } from '../hooks/useData'

const categoryOptions = [
  { value: '', label: '全部分类' },
  { value: '数据查询', label: '数据查询' },
  { value: '文档生成', label: '文档生成' },
  { value: '自动化', label: '自动化' },
  { value: '分析', label: '分析' },
]

function SkillsPage() {
  const [category, setCategory] = useState('')
  const [search, setSearch] = useState('')
  const { data: skills, loading, error, refetch } = useSkills()

  const filtered = skills?.filter((s) => {
    const matchCategory = !category || s.category === category
    const matchSearch = !search || (s.name || '').includes(search) || (s.name_cn || '').includes(search) || (s.description || s.desc || '').includes(search)
    return matchCategory && matchSearch
  }) || []

  if (loading) return <Loading text="加载技能列表..." />

  if (error) return <Error message={error.message} onRetry={refetch} />

  return (
    <div>
      <h2 className="text-xl font-bold mb-4">🛠️ 技能</h2>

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
            placeholder="搜索技能..."
            className="w-full pl-9 pr-4 py-2 border border-slate-200 rounded-md text-sm outline-none focus:border-primary"
            value={search}
            onChange={(e) => setSearch(e.target.value)}
          />
        </div>
      </div>

      {/* 列表 */}
      {filtered.length > 0 ? (
        <div className="space-y-3">
          {filtered.map((skill) => (
            <div
              key={skill.id}
              className="flex items-center gap-4 p-4 bg-white border border-slate-200 rounded-xl hover:border-primary-border hover:shadow-md transition-all cursor-pointer"
            >
              <div
                className="w-10 h-10 rounded-lg flex items-center justify-center shrink-0"
                style={{ backgroundColor: skill.bg, color: skill.color }}
              >
                <i className={`fas ${skill.icon || 'fa-cog'}`} />
              </div>
              <div className="flex-1 min-w-0">
                <div className="font-medium flex items-center gap-2">
                  {skill.name_cn || skill.name}
                  {skill.dataSource === 'DEMO' && <DemoDataChip />}
                </div>
                <div className="text-sm text-slate-500">{skill.description || skill.desc}</div>
              </div>
              <div className="text-xs text-slate-400 bg-slate-100 px-2 py-1 rounded-full whitespace-nowrap">
                {skill.usage || 0} 个智能体使用
              </div>
            </div>
          ))}
        </div>
      ) : (
        <Empty text="没有找到匹配的技能" />
      )}
    </div>
  )
}

export default SkillsPage
