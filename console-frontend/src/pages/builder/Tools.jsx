import { useState } from 'react'
import { useApi } from '../../hooks/useApi'
import { Loading } from '../../components/common/Loading'
import { ErrorState } from '../../components/common/ErrorState'
import { DemoDataChip } from '../../components/common/DemoDataChip'

const TITLE = '🔧 工具集成'
const DESC = 'Agent 可调用的工具 — 来自 skills + resources 数据'

export default function Tools() {
  const [keyword, setKeyword] = useState('')

  const { data: skillsData, loading: skLoading, error: skError, reload: skReload } = useApi('/api/v1/skills?page=1&pageSize=100', [])
  const { data: resourcesData, loading: rLoading } = useApi('/api/v1/resources?page=1&pageSize=100', [])

  const loading = skLoading || rLoading
  const error = skError
  const skills = Array.isArray(skillsData) ? skillsData : (skillsData?.items || [])
  const resources = Array.isArray(resourcesData) ? resourcesData : (resourcesData?.items || [])

  // resources 表混着 kb / ds / metric 三种类型 —— 只有知识库才是「工具」，
  // 数据集和指标不是工具，把它们算进「总调用入口」是在编数字
  const kbResources = resources.filter(r => r.type === 'kb')

  function load() { skReload() }

  const filtered = keyword
    ? skills.filter(s => {
        const k = keyword.toLowerCase()
        return (s.name || '').toLowerCase().includes(k) ||
               (s.nameCn || s.name_cn || '').toLowerCase().includes(k) ||
               (s.description || s.desc || '').toLowerCase().includes(k) ||
               (s.type || '').toLowerCase().includes(k)
      })
    : skills

  return (
    <div className="max-w-6xl space-y-4">
      <div className="flex items-center justify-between">
        <div>
          <h1 className="text-xl font-bold mb-1">{TITLE}</h1>
          <p className="text-slate-500 text-sm">{DESC}</p>
        </div>
        <button onClick={load}
                className="px-3 py-1.5 text-slate-500 hover:text-brand-500 text-sm border border-slate-200 rounded-lg">
          <i className="fa-solid fa-rotate mr-1" /> 刷新
        </button>
      </div>

      <div className="grid grid-cols-3 gap-4">
        <Stat label="技能 (可调用工具)" value={skills.length} icon="fa-toolbox" color="brand" />
        <Stat label="知识库资源 (kb)" value={kbResources.length} icon="fa-database" color="emerald" />
        <Stat label="全部资源 (kb/ds/指标)" value={resources.length} icon="fa-plug" color="amber" />
      </div>

      <div className="bg-white rounded-xl border border-slate-200 overflow-hidden">
        <div className="px-5 py-3 border-b border-slate-100 flex items-center gap-3">
          <div className="flex-1 max-w-sm relative">
            <i className="fa-solid fa-search absolute left-3 top-1/2 -translate-y-1/2 text-slate-400 text-sm" />
            <input type="text" placeholder="搜索 name / desc / type"
                   value={keyword}
                   onChange={e => setKeyword(e.target.value)}
                   className="w-full pl-9 pr-3 py-2 text-sm border border-slate-200 rounded-lg focus:outline-none focus:ring-2 focus:ring-brand-200" />
          </div>
          <div className="text-xs text-slate-500">共 {filtered.length} 个</div>
        </div>

        {error ? (
          <div className="px-5 py-4"><ErrorState error={`加载失败:${error}`} onRetry={skReload} /></div>
        ) : loading ? (
          <Loading className="px-5 py-12" />
        ) : (
          <table className="w-full text-sm">
            <thead className="bg-slate-50 text-slate-500 text-xs uppercase">
              <tr>
                <th className="text-left px-5 py-2 font-medium">name</th>
                <th className="text-left px-5 py-2 font-medium">type</th>
                <th className="text-left px-5 py-2 font-medium">category</th>
                <th className="text-left px-5 py-2 font-medium">描述</th>
                <th className="text-left px-5 py-2 font-medium">author</th>
                <th className="text-left px-5 py-2 font-medium">version</th>
              </tr>
            </thead>
            <tbody className="divide-y divide-slate-100">
              {filtered.map(s => (
                <tr key={s.id} className="hover:bg-slate-50">
                  <td className="px-5 py-3 font-mono text-xs text-slate-800">
                    <span className="inline-flex items-center gap-1.5">
                      {s.nameCn || s.name_cn || s.name || '—'}
                      {s.dataSource === 'DEMO' && <DemoDataChip />}
                    </span>
                  </td>
                  <td className="px-5 py-3 text-slate-600 text-xs">{s.type || '—'}</td>
                  <td className="px-5 py-3 text-slate-600 text-xs">{s.category || '—'}</td>
                  <td className="px-5 py-3 text-slate-500 text-xs max-w-md truncate" title={s.description || s.desc}>
                    {s.description || s.desc || '—'}
                  </td>
                  <td className="px-5 py-3 text-slate-500 text-xs">{s.author || '—'}</td>
                  <td className="px-5 py-3 text-slate-500 text-xs font-mono">{s.version || '—'}</td>
                </tr>
              ))}
              {filtered.length === 0 && (
                <tr><td colSpan="6" className="px-5 py-10 text-center text-slate-400">该筛选下无工具</td></tr>
              )}
            </tbody>
          </table>
        )}
      </div>

      <div className="text-xs text-slate-400 px-1">
        数据源:<code>skills</code> + <code>resources</code> · 工具启用 / 鉴权配置见 skill 详情。
        资源表混着 kb / ds / metric 三种类型,只有知识库算工具入口。
      </div>
    </div>
  )
}

function Stat({ label, value, icon, color }) {
  const palette = {
    brand:   'bg-brand-50 text-brand-600 border-brand-100',
    emerald: 'bg-emerald-50 text-emerald-600 border-emerald-100',
    amber:   'bg-amber-50 text-amber-600 border-amber-100',
  }[color] || 'bg-slate-50 text-slate-600 border-slate-100'
  return (
    <div className="bg-white rounded-xl border border-slate-200 px-5 py-4 flex items-center gap-4">
      <div className={`w-10 h-10 rounded-lg flex items-center justify-center border ${palette}`}>
        <i className={`fa-solid ${icon}`} />
      </div>
      <div>
        <div className="text-2xl font-bold text-slate-800">{value}</div>
        <div className="text-xs text-slate-500">{label}</div>
      </div>
    </div>
  )
}
