import { useEffect, useState } from 'react'
import { Link } from 'react-router-dom'
import { api } from '../../services/api'

const TITLE = '📐 流程编排'
const DESC = '可视化编排多步骤工作流'

function PublishedBadge({ published }) {
  return published
    ? <span className="inline-block px-2 py-0.5 text-xs rounded border bg-emerald-50 text-emerald-700 border-emerald-100">已发布</span>
    : <span className="inline-block px-2 py-0.5 text-xs rounded border bg-amber-50 text-amber-700 border-amber-100">草稿</span>
}

export default function Workflows() {
  const [data, setData] = useState({ items: [], total: 0 })
  const [loading, setLoading] = useState(true)
  const [error, setError] = useState('')
  const [keyword, setKeyword] = useState('')
  const [page, setPage] = useState(1)
  const pageSize = 20
  const [selected, setSelected] = useState(null)

  async function load() {
    setLoading(true)
    setError('')
    try {
      const r = await api.get(`/api/v1/workflows?page=${page}&pageSize=${pageSize}`)
      setData(r || { items: [], total: 0 })
    } catch (e) {
      setError(String(e.message || e))
    } finally {
      setLoading(false)
    }
  }

  useEffect(() => { load() }, [page])

  const filtered = keyword
    ? (data.items || []).filter(w =>
        (w.name || '').includes(keyword) || (w.description || '').includes(keyword))
    : (data.items || [])

  async function publish(w) {
    try {
      await api.put(`/api/v1/workflows/${w.id}`, {
        ...w,
        published: !w.published,
      })
      load()
    } catch (e) {
      setError(String(e.message || e))
    }
  }

  async function remove(w) {
    if (!window.confirm(`确认删除流程 "${w.name}" ?`)) return
    try {
      await api.del(`/api/v1/workflows/${w.id}`)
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
              placeholder="搜索名称或描述"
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
                <th className="text-left px-5 py-2 font-medium">名称</th>
                <th className="text-left px-5 py-2 font-medium">描述</th>
                <th className="text-left px-5 py-2 font-medium">节点 / 边</th>
                <th className="text-left px-5 py-2 font-medium">状态</th>
                <th className="text-left px-5 py-2 font-medium">更新时间</th>
                <th className="text-right px-5 py-2 font-medium">操作</th>
              </tr>
            </thead>
            <tbody className="divide-y divide-slate-100">
              {filtered.map(w => (
                <tr key={w.id} className="hover:bg-slate-50 cursor-pointer"
                    onClick={() => setSelected(selected?.id === w.id ? null : w)}>
                  <td className="px-5 py-3 font-medium text-slate-800">{w.name}</td>
                  <td className="px-5 py-3 text-slate-500 truncate max-w-md">{w.description || '-'}</td>
                  <td className="px-5 py-3 text-slate-500 text-xs">
                    {(w.nodes || []).length} 节点 / {(w.edges || []).length} 边
                  </td>
                  <td className="px-5 py-3"><PublishedBadge published={w.published} /></td>
                  <td className="px-5 py-3 text-slate-500 text-xs">{(w.updatedAt || '').replace('T', ' ').slice(0, 16)}</td>
                  <td className="px-5 py-3 text-right" onClick={e => e.stopPropagation()}>
                    <button onClick={() => publish(w)}
                            className="text-xs text-brand-600 hover:underline mr-3">
                      {w.published ? '取消发布' : '发布'}
                    </button>
                    <button onClick={() => remove(w)}
                            className="text-xs text-red-600 hover:underline">
                      删除
                    </button>
                  </td>
                </tr>
              ))}
              {filtered.length === 0 && (
                <tr><td colSpan="6" className="px-5 py-10 text-center text-slate-400">
                  暂无流程 — 通过 API 创建或参考 <Link to="/admin/builder/agents" className="text-brand-600 hover:underline">智能体编排</Link>
                </td></tr>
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

      {selected && (
        <div className="bg-white rounded-xl border border-slate-200 p-5">
          <div className="flex items-center justify-between mb-3">
            <div>
              <div className="text-sm font-semibold text-slate-800">流程详情：{selected.name}</div>
              <div className="text-xs text-slate-500 mt-0.5">{selected.id}</div>
            </div>
            <button onClick={() => setSelected(null)}
                    className="text-xs text-slate-500 hover:text-slate-700">关闭</button>
          </div>
          <div className="grid grid-cols-1 md:grid-cols-2 gap-4 text-sm">
            <div>
              <div className="text-xs text-slate-500 mb-1">入口节点</div>
              <div className="font-mono text-xs bg-slate-50 px-3 py-2 rounded">{selected.entryNodeId || '(未设置)'}</div>
            </div>
            <div>
              <div className="text-xs text-slate-500 mb-1">节点列表</div>
              <div className="bg-slate-50 px-3 py-2 rounded text-xs space-y-1">
                {(selected.nodes || []).length === 0 && <div className="text-slate-400">无</div>}
                {(selected.nodes || []).map(n => (
                  <div key={n.id} className="font-mono">
                    <span className="text-slate-700">{n.id}</span>
                    <span className="text-slate-400"> · </span>
                    <span className="text-slate-500">{n.type}</span>
                    {n.label && <span className="text-slate-400"> · {n.label}</span>}
                  </div>
                ))}
              </div>
            </div>
          </div>
        </div>
      )}
    </div>
  )
}