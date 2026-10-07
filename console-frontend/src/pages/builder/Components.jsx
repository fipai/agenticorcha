import { useEffect, useState } from 'react'
import { api } from '../../services/api'

const TITLE = '🧩 组件库'
const DESC = 'Agent 可复用的能力组件 — 来自 skills + agents 数据聚合'

export default function Components() {
  const [skills, setSkills] = useState([])
  const [agents, setAgents] = useState([])
  const [loading, setLoading] = useState(true)
  const [error, setError] = useState('')
  const [keyword, setKeyword] = useState('')
  const [category, setCategory] = useState('')

  async function load() {
    setLoading(true)
    setError('')
    try {
      const [s, a] = await Promise.all([
        api.get('/api/v1/skills?page=1&pageSize=100'),
        api.get('/api/v1/agents?page=1&pageSize=100'),
      ])
      setSkills(Array.isArray(s) ? s : (s?.items || []))
      setAgents(Array.isArray(a) ? a : (a?.items || []))
    } catch (e) {
      setError(String(e.message || e))
    } finally {
      setLoading(false)
    }
  }

  useEffect(() => { load() }, [])

  const categories = [...new Set(skills.map(s => s.category).filter(Boolean))]

  const filtered = skills.filter(s => {
    if (category && s.category !== category) return false
    if (keyword) {
      const k = keyword.toLowerCase()
      return (s.name || '').toLowerCase().includes(k) ||
             (s.nameCn || s.name_cn || '').toLowerCase().includes(k) ||
             (s.description || s.desc || '').toLowerCase().includes(k)
    }
    return true
  })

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

      <div className="grid grid-cols-4 gap-4">
        <Stat label="组件总数" value={skills.length} icon="fa-puzzle-piece" color="brand" />
        <Stat label="分类数" value={categories.length} icon="fa-tags" color="emerald" />
        <Stat label="Agent 数" value={agents.length} icon="fa-robot" color="amber" />
        <Stat label="平均组件/Agent" value={agents.length ? (skills.length / agents.length).toFixed(1) : '—'} icon="fa-link" color="sky" />
      </div>

      <div className="bg-white rounded-xl border border-slate-200 overflow-hidden">
        <div className="px-5 py-3 border-b border-slate-100 flex items-center gap-3 flex-wrap">
          <div className="flex-1 max-w-sm relative">
            <i className="fa-solid fa-search absolute left-3 top-1/2 -translate-y-1/2 text-slate-400 text-sm" />
            <input type="text" placeholder="搜索 name / desc"
                   value={keyword}
                   onChange={e => setKeyword(e.target.value)}
                   className="w-full pl-9 pr-3 py-2 text-sm border border-slate-200 rounded-lg focus:outline-none focus:ring-2 focus:ring-brand-200" />
          </div>
          <select value={category} onChange={e => setCategory(e.target.value)}
                  className="px-2 py-1 text-sm border border-slate-200 rounded-lg">
            <option value="">全部分类</option>
            {categories.map(c => <option key={c} value={c}>{c}</option>)}
          </select>
          <div className="text-xs text-slate-500">共 {filtered.length} 个</div>
        </div>

        {error ? (
          <div className="px-5 py-8 text-center text-red-600 text-sm">加载失败:{error}</div>
        ) : loading ? (
          <div className="px-5 py-12 text-center text-slate-400 text-sm">加载中…</div>
        ) : (
          <table className="w-full text-sm">
            <thead className="bg-slate-50 text-slate-500 text-xs uppercase">
              <tr>
                <th className="text-left px-5 py-2 font-medium">name</th>
                <th className="text-left px-5 py-2 font-medium">分类</th>
                <th className="text-left px-5 py-2 font-medium">类型</th>
                <th className="text-left px-5 py-2 font-medium">描述</th>
                <th className="text-left px-5 py-2 font-medium">版本</th>
              </tr>
            </thead>
            <tbody className="divide-y divide-slate-100">
              {filtered.map(s => (
                <tr key={s.id} className="hover:bg-slate-50">
                  <td className="px-5 py-3 font-mono text-xs text-slate-800">
                    {s.nameCn || s.name_cn || s.name || '—'}
                  </td>
                  <td className="px-5 py-3 text-slate-600 text-xs">{s.category || '—'}</td>
                  <td className="px-5 py-3 text-slate-600 text-xs">{s.type || '—'}</td>
                  <td className="px-5 py-3 text-slate-500 text-xs max-w-md truncate" title={s.description || s.desc}>
                    {s.description || s.desc || '—'}
                  </td>
                  <td className="px-5 py-3 text-slate-500 text-xs font-mono">{s.version || '—'}</td>
                </tr>
              ))}
              {filtered.length === 0 && (
                <tr><td colSpan="5" className="px-5 py-10 text-center text-slate-400">该筛选下无组件</td></tr>
              )}
            </tbody>
          </table>
        )}
      </div>

      <div className="text-xs text-slate-400 px-1">
        数据源:<code>skills</code> + <code>agents</code> 聚合 · 独立组件 schema 待补
      </div>
    </div>
  )
}

function Stat({ label, value, icon, color }) {
  const palette = {
    brand:   'bg-brand-50 text-brand-600 border-brand-100',
    emerald: 'bg-emerald-50 text-emerald-600 border-emerald-100',
    amber:   'bg-amber-50 text-amber-600 border-amber-100',
    sky:     'bg-sky-50 text-sky-600 border-sky-100',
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
