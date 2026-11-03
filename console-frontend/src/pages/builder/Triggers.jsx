import { useState } from 'react'
import { Link } from 'react-router-dom'
import { api } from '../../services/api'
import { useApi } from '../../hooks/useApi'
import { Loading } from '../../components/common/Loading'
import { ErrorState } from '../../components/common/ErrorState'
import { DemoDataChip } from '../../components/common/DemoDataChip'

const TITLE = '⚡ 触发规则'
const DESC = '管理触发规则（定时 / 事件 / Webhook）'

function TypeBadge({ type }) {
  const map = {
    CRON:      'bg-sky-50 text-sky-700 border-sky-100',
    EVENT:     'bg-emerald-50 text-emerald-700 border-emerald-100',
    WEBHOOK:   'bg-violet-50 text-violet-700 border-violet-100',
    MANUAL:    'bg-slate-50 text-slate-500 border-slate-200',
  }
  // 上游没给 type 就是没有 —— 不拿一个猜测的类型顶替
  if (!type) {
    return <span className="inline-block px-2 py-0.5 text-xs rounded border bg-slate-50 text-slate-400 border-slate-200">—</span>
  }
  const cls = map[type] || 'bg-slate-50 text-slate-500 border-slate-200'
  return <span className={`inline-block px-2 py-0.5 text-xs rounded border ${cls}`}>{type}</span>
}

function EnabledBadge({ enabled }) {
  return enabled
    ? <span className="inline-block px-2 py-0.5 text-xs rounded border bg-emerald-50 text-emerald-700 border-emerald-100">已启用</span>
    : <span className="inline-block px-2 py-0.5 text-xs rounded border bg-slate-50 text-slate-500 border-slate-200">已停用</span>
}

export default function Triggers() {
  const [page, setPage] = useState(1)
  const pageSize = 20
  const { data, loading, error, reload } = useApi(`/api/v1/triggers?page=${page}&pageSize=${pageSize}`, [page])
  const [keyword, setKeyword] = useState('')
  const [actionError, setActionError] = useState('')

  function load() { reload() }

  const filtered = keyword
    ? (data.items || []).filter(t =>
        (t.name || '').includes(keyword) || (t.agentId || '').includes(keyword))
    : (data.items || [])

  async function toggleEnabled(t) {
    setActionError('')
    try {
      // 只带 enabled —— 把 name/type 一起回抄一遍反而可能把没填的字段写成空
      await api.put(`/api/v1/triggers/${t.id}`, { enabled: !t.enabled })
      load()
    } catch (e) {
      setActionError(String(e.message || e))
    }
  }

  async function remove(t) {
    if (!window.confirm(`确认删除触发规则 "${t.name}" ?`)) return
    setActionError('')
    try {
      await api.del(`/api/v1/triggers/${t.id}`)
      load()
    } catch (e) {
      setActionError(String(e.message || e))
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
        {actionError && (
          <div className="px-5 py-3 border-b border-red-100 bg-red-50 text-red-700 text-sm">
            操作失败:{actionError}
          </div>
        )}
        <div className="px-5 py-3 border-b border-slate-100 flex items-center gap-3">
          <div className="flex-1 max-w-sm relative">
            <i className="fa-solid fa-search absolute left-3 top-1/2 -translate-y-1/2 text-slate-400 text-sm" />
            <input
              type="text"
              placeholder="搜索名称或智能体 ID"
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
                <th className="text-left px-5 py-2 font-medium">类型</th>
                <th className="text-left px-5 py-2 font-medium">调度 / 规则</th>
                <th className="text-left px-5 py-2 font-medium">智能体 ID</th>
                <th className="text-left px-5 py-2 font-medium">状态</th>
                <th className="text-left px-5 py-2 font-medium">更新时间</th>
                <th className="text-right px-5 py-2 font-medium">操作</th>
              </tr>
            </thead>
            <tbody className="divide-y divide-slate-100">
              {filtered.map(t => (
                <tr key={t.id} className="hover:bg-slate-50">
                  <td className="px-5 py-3 font-medium text-slate-800">
                    <span className="inline-flex items-center gap-1.5">
                      {t.name || '—'}
                      {t.dataSource === 'DEMO' && <DemoDataChip />}
                    </span>
                  </td>
                  <td className="px-5 py-3"><TypeBadge type={t.type} /></td>
                  <td className="px-5 py-3 text-slate-500 font-mono text-xs">{t.schedule || '—'}</td>
                  <td className="px-5 py-3 text-slate-500 text-xs">{t.agentId || '—'}</td>
                  <td className="px-5 py-3"><EnabledBadge enabled={t.enabled} /></td>
                  <td className="px-5 py-3 text-slate-500 text-xs">
                    {t.updatedAt ? String(t.updatedAt).replace('T', ' ').slice(0, 16) : '—'}
                  </td>
                  <td className="px-5 py-3 text-right">
                    <button onClick={() => toggleEnabled(t)}
                            className="text-xs text-brand-600 hover:underline mr-3">
                      {t.enabled ? '停用' : '启用'}
                    </button>
                    <button onClick={() => remove(t)}
                            className="text-xs text-red-600 hover:underline">
                      删除
                    </button>
                  </td>
                </tr>
              ))}
              {filtered.length === 0 && (
                <tr><td colSpan="7" className="px-5 py-10 text-center text-slate-400">
                  暂无触发规则 — 可在 <Link to="/admin/builder/agents" className="text-brand-600 hover:underline">智能体</Link> 上挂载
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
    </div>
  )
}