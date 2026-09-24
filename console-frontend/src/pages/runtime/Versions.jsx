import { useEffect, useState } from 'react'
import { api } from '../../services/api'

const TITLE = '📦 版本管理'
const DESC = '智能体版本列表与回滚'

function ActiveBadge({ active }) {
  return active
    ? <span className="inline-block px-2 py-0.5 text-xs rounded border bg-emerald-50 text-emerald-700 border-emerald-100">当前版本</span>
    : <span className="inline-block px-2 py-0.5 text-xs rounded border bg-slate-50 text-slate-500 border-slate-200">历史版本</span>
}

export default function Versions() {
  const [data, setData] = useState({ items: [], total: 0 })
  const [loading, setLoading] = useState(true)
  const [error, setError] = useState('')
  const [keyword, setKeyword] = useState('')
  const [page, setPage] = useState(1)
  const pageSize = 20

  async function load() {
    setLoading(true)
    setError('')
    try {
      const r = await api.get(`/api/v1/runtime/versions?page=${page}&pageSize=${pageSize}`)
      setData(r || { items: [], total: 0 })
    } catch (e) {
      setError(String(e.message || e))
    } finally {
      setLoading(false)
    }
  }

  useEffect(() => { load() }, [page])

  const filtered = keyword
    ? (data.items || []).filter(v =>
        (v.version || '').includes(keyword) || (v.agentId || '').includes(keyword))
    : (data.items || [])

  async function rollback(v) {
    if (!window.confirm(`确认回滚到版本 ${v.version} ?`)) return
    try {
      await api.put(`/api/v1/runtime/versions/${v.id}/rollback`, {})
      load()
    } catch (e) {
      setError(String(e.message || e))
    }
  }

  return (
    <div className="max-w-6xl space-y-4">
      <div className="flex items-center justify-between">
        <div>
          <h1 className="text-xl font-bold mb-1">{TITLE}</h1>
          <p className="text-slate-500 text-sm">{DESC}</p>
        </div>
      </div>

      <div className="bg-white rounded-xl border border-slate-200 overflow-hidden">
        <div className="px-5 py-3 border-b border-slate-100 flex items-center gap-3">
          <div className="flex-1 max-w-sm relative">
            <i className="fa-solid fa-search absolute left-3 top-1/2 -translate-y-1/2 text-slate-400 text-sm" />
            <input
              type="text"
              placeholder="搜索版本号或智能体 ID"
              value={keyword}
              onChange={e => setKeyword(e.target.value)}
              className="w-full pl-9 pr-3 py-2 text-sm border border-slate-200 rounded-lg focus:outline-none focus:ring-2 focus:ring-brand-200"
            />
          </div>
          <div className="text-xs text-slate-500">共 {data.total || filtered.length} 条</div>
        </div>

        {error ? (
          <div className="px-5 py-8 text-center text-red-600 text-sm">加载失败：{error}</div>
        ) : loading ? (
          <div className="px-5 py-12 text-center text-slate-400 text-sm">加载中…</div>
        ) : (
          <table className="w-full text-sm">
            <thead className="bg-slate-50 text-slate-500 text-xs uppercase">
              <tr>
                <th className="text-left px-5 py-2 font-medium">版本</th>
                <th className="text-left px-5 py-2 font-medium">智能体 ID</th>
                <th className="text-left px-5 py-2 font-medium">兼容性</th>
                <th className="text-left px-5 py-2 font-medium">状态</th>
                <th className="text-left px-5 py-2 font-medium">作者</th>
                <th className="text-left px-5 py-2 font-medium">发布时间</th>
                <th className="text-right px-5 py-2 font-medium">操作</th>
              </tr>
            </thead>
            <tbody className="divide-y divide-slate-100">
              {filtered.map(v => (
                <tr key={v.id} className="hover:bg-slate-50">
                  <td className="px-5 py-3 font-mono font-medium text-slate-800">v{v.version}</td>
                  <td className="px-5 py-3 text-slate-500 text-xs font-mono">{v.agentId}</td>
                  <td className="px-5 py-3 text-slate-500 text-xs">{v.compatibility || '-'}</td>
                  <td className="px-5 py-3"><ActiveBadge active={v.active} /></td>
                  <td className="px-5 py-3 text-slate-500 text-xs">{v.author || '-'}</td>
                  <td className="px-5 py-3 text-slate-500 text-xs">{(v.releasedAt || '').replace('T', ' ').slice(0, 16)}</td>
                  <td className="px-5 py-3 text-right">
                    <button onClick={() => rollback(v)}
                            disabled={v.active}
                            className="text-xs text-brand-600 hover:underline disabled:text-slate-300 disabled:cursor-not-allowed">
                      回滚到此版本
                    </button>
                  </td>
                </tr>
              ))}
              {filtered.length === 0 && (
                <tr><td colSpan="7" className="px-5 py-10 text-center text-slate-400">暂无版本记录</td></tr>
              )}
            </tbody>
          </table>
        )}

        {data.total > pageSize && (
          <div className="px-5 py-3 border-t border-slate-100 flex items-center justify-between text-xs text-slate-500">
            <div>第 {page} 页 / 共 {Math.ceil(data.total / pageSize)} 页</div>
            <div className="flex gap-2">
              <button onClick={() => setPage(p => Math.max(1, p - 1))} disabled={page === 1}
                      className="px-3 py-1 rounded border border-slate-200 disabled:opacity-50 hover:bg-slate-50">
                上一页
              </button>
              <button onClick={() => setPage(p => p + 1)} disabled={!data.hasNext}
                      className="px-3 py-1 rounded border border-slate-200 disabled:opacity-50 hover:bg-slate-50">
                下一页
              </button>
            </div>
          </div>
        )}
      </div>

      <div className="bg-amber-50 border border-amber-200 rounded-lg px-4 py-3 text-xs text-amber-700">
        <i className="fa-solid fa-info-circle mr-1" />
        回滚为审计记录,不会立刻修改当前 active 版本。版本切换需要走 <code className="font-mono">PUT /api/v1/runtime/versions/{'{id}'}/rollback</code>。
      </div>
    </div>
  )
}