import { useEffect, useState } from 'react'
import { api } from '../../services/api'

const TITLE = '🧭 路由网关'
const DESC = 'unified → single_agent / direct_llm 路由状态 + drain 控制'

export default function Gateway() {
  const [drainStatus, setDrainStatus] = useState(null)
  const [agents, setAgents] = useState([])
  const [loading, setLoading] = useState(true)
  const [error, setError] = useState('')
  const [busy, setBusy] = useState(false)

  async function load() {
    setLoading(true)
    setError('')
    try {
      const [d, a] = await Promise.all([
        api.get('/api/admin/drain/status').catch(e => ({ error: String(e.message || e) })),
        api.get('/api/v1/agents?page=1&pageSize=50'),
      ])
      setDrainStatus(d && !d.error ? d : null)
      if (d?.error) setError(d.error)
      setAgents(Array.isArray(a) ? a : (a?.items || []))
    } catch (e) {
      setError(String(e.message || e))
    } finally {
      setLoading(false)
    }
  }

  useEffect(() => { load() }, [])

  async function drain(action) {
    if (!window.confirm(`确认${action === 'start' ? '开启' : '关闭'} drain?`)) return
    setBusy(true)
    try {
      await api.post(`/api/admin/drain/${action}`, {})
      await load()
    } catch (e) {
      alert(`操作失败:${e.message || e}`)
    } finally {
      setBusy(false)
    }
  }

  const draining = drainStatus?.draining ?? drainStatus?.is_draining ?? false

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

      <div className="bg-white rounded-xl border border-slate-200 p-5">
        <div className="flex items-center justify-between">
          <div>
            <div className="flex items-center gap-3">
              <h2 className="text-sm font-semibold text-slate-700">Drain 状态</h2>
              <span className={`inline-block px-2 py-0.5 text-xs rounded border ${
                draining
                  ? 'bg-amber-50 text-amber-700 border-amber-100'
                  : 'bg-emerald-50 text-emerald-700 border-emerald-100'
              }`}>
                {draining ? 'draining…' : 'normal'}
              </span>
            </div>
            <p className="text-xs text-slate-500 mt-1">
              drain 开启后,unified 停止接受新 chat 请求,已有会话继续完成。
              用于滚动重启 / 切流。
            </p>
            {drainStatus && (
              <pre className="mt-3 text-[11px] text-slate-500 bg-slate-50 p-2 rounded overflow-x-auto">
                {JSON.stringify(drainStatus, null, 2)}
              </pre>
            )}
          </div>
          <div className="flex flex-col gap-2">
            <button onClick={() => drain('start')} disabled={busy || draining}
                    className="px-4 py-2 bg-amber-500 hover:bg-amber-600 disabled:bg-slate-300 text-white rounded-lg text-sm font-medium">
              <i className="fa-solid fa-pause mr-1" /> 开启 drain
            </button>
            <button onClick={() => drain('stop')} disabled={busy || !draining}
                    className="px-4 py-2 bg-emerald-500 hover:bg-emerald-600 disabled:bg-slate-300 text-white rounded-lg text-sm font-medium">
              <i className="fa-solid fa-play mr-1" /> 关闭 drain
            </button>
          </div>
        </div>
      </div>

      <div className="bg-white rounded-xl border border-slate-200 overflow-hidden">
        <div className="px-5 py-3 border-b border-slate-100">
          <h2 className="text-sm font-semibold text-slate-700">路由目标 Agent</h2>
          <p className="text-xs text-slate-500 mt-1">unified 按 conversation_id 路由到这里</p>
        </div>

        {error ? (
          <div className="px-5 py-6 text-center text-amber-700 text-sm">
            drain status 加载失败:{error}(需 X-Internal-Token)
          </div>
        ) : loading ? (
          <div className="px-5 py-12 text-center text-slate-400 text-sm">加载中…</div>
        ) : (
          <table className="w-full text-sm">
            <thead className="bg-slate-50 text-slate-500 text-xs uppercase">
              <tr>
                <th className="text-left px-5 py-2 font-medium">id</th>
                <th className="text-left px-5 py-2 font-medium">name</th>
                <th className="text-left px-5 py-2 font-medium">version</th>
                <th className="text-left px-5 py-2 font-medium">enabled</th>
              </tr>
            </thead>
            <tbody className="divide-y divide-slate-100">
              {agents.map(a => (
                <tr key={a.id} className="hover:bg-slate-50">
                  <td className="px-5 py-2.5 text-slate-500 text-xs font-mono">{a.id}</td>
                  <td className="px-5 py-2.5 text-slate-700">{a.name}</td>
                  <td className="px-5 py-2.5 text-slate-500 text-xs font-mono">{a.version || '—'}</td>
                  <td className="px-5 py-2.5">
                    <span className={`inline-block px-2 py-0.5 text-xs rounded border ${
                      a.enabled !== false
                        ? 'bg-emerald-50 text-emerald-700 border-emerald-100'
                        : 'bg-slate-50 text-slate-500 border-slate-200'
                    }`}>
                      {a.enabled !== false ? 'enabled' : 'disabled'}
                    </span>
                  </td>
                </tr>
              ))}
              {agents.length === 0 && (
                <tr><td colSpan="4" className="px-5 py-10 text-center text-slate-400">暂无 Agent</td></tr>
              )}
            </tbody>
          </table>
        )}
      </div>

      <div className="text-xs text-slate-400 px-1">
        数据源:unified gateway <code>/api/admin/drain/*</code> + <code>/api/v1/agents</code>
      </div>
    </div>
  )
}
