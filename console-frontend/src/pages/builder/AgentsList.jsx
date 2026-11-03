import { useState } from 'react'
import { Link } from 'react-router-dom'
import { useApi } from '../../hooks/useApi'
import { Loading } from '../../components/common/Loading'
import { ErrorState } from '../../components/common/ErrorState'
import { DemoDataChip } from '../../components/common/DemoDataChip'

const TITLE = '🤖 智能体列表'
const DESC = '管理所有智能体'

function StatusBadge({ status }) {
  const map = {
    RUNNING:  'bg-emerald-50 text-emerald-700 border-emerald-100',
    PAUSED:   'bg-amber-50 text-amber-700 border-amber-100',
    OFFLINE:  'bg-slate-100 text-slate-500 border-slate-200',
    PENDING:  'bg-sky-50 text-sky-700 border-sky-100',
    DRAFT:    'bg-slate-50 text-slate-500 border-slate-200',
  }
  const cls = map[status] || map.PENDING
  return <span className={`inline-block px-2 py-0.5 text-xs rounded border ${cls}`}>{status || 'UNKNOWN'}</span>
}

export default function AgentsList() {
  const [page, setPage] = useState(1)
  const pageSize = 20
  const { data, loading, error, reload } = useApi(`/api/v1/agents?page=${page}&pageSize=${pageSize}`, [page])
  const [keyword, setKeyword] = useState('')

  const filtered = keyword
    ? (data.items || []).filter(a =>
        (a.name || '').includes(keyword) || (a.description || '').includes(keyword))
    : (data.items || [])

  return (
    <div className="max-w-6xl space-y-4">
      <div className="flex items-center justify-between">
        <div>
          <h1 className="text-xl font-bold mb-1">{TITLE}</h1>
          <p className="text-slate-500 text-sm">{DESC}</p>
        </div>
        <a href="/admin/builder/agents/new"
           className="inline-flex items-center gap-2 px-4 py-2 bg-brand-500 hover:bg-brand-600 text-white rounded-lg text-sm font-medium shadow-sm">
          <i className="fa-solid fa-plus" /> 新建智能体
        </a>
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
          <div className="px-5 py-4"><ErrorState error={`加载失败:${error}`} onRetry={reload} /></div>
        ) : loading ? (
          <Loading className="px-5 py-12" />
        ) : (
          <table className="w-full text-sm">
            <thead className="bg-slate-50 text-slate-500 text-xs uppercase">
              <tr>
                <th className="text-left px-5 py-2 font-medium">名称</th>
                <th className="text-left px-5 py-2 font-medium">描述</th>
                <th className="text-left px-5 py-2 font-medium">状态</th>
                <th className="text-left px-5 py-2 font-medium">所有者</th>
                <th className="text-left px-5 py-2 font-medium">更新时间</th>
              </tr>
            </thead>
            <tbody className="divide-y divide-slate-100">
              {filtered.map(a => (
                <tr key={a.id || a.agentId} className="hover:bg-slate-50">
                  <td className="px-5 py-3 font-medium text-slate-800">
                    <span className="inline-flex items-center gap-1.5">
                      <Link to={`/admin/builder/agents/${a.id || a.agentId}`} className="text-brand-700 hover:underline">
                        {a.name}
                      </Link>
                      {a.dataSource === 'DEMO' && <DemoDataChip />}
                    </span>
                  </td>
                  <td className="px-5 py-3 text-slate-500 truncate max-w-md">{a.description}</td>
                  <td className="px-5 py-3"><StatusBadge status={a.status} /></td>
                  <td className="px-5 py-3 text-slate-500 text-xs">{a.ownerType || '-'} / {a.ownerId || '-'}</td>
                  <td className="px-5 py-3 text-slate-500 text-xs">
                    {a.updatedAt ? String(a.updatedAt).replace('T', ' ').slice(0, 16) : '—'}
                  </td>
                </tr>
              ))}
              {filtered.length === 0 && (
                <tr><td colSpan="5" className="px-5 py-10 text-center text-slate-400">暂无智能体</td></tr>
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
    </div>
  )
}
