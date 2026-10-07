import { useEffect, useState } from 'react'
import { api } from '../../services/api'

const TITLE = '⚡ MCP 设置'
const DESC = 'Model Context Protocol 服务器连接 — 接入第三方工具 / 数据源(P2-5)'

const STATUS_PALETTE = {
  healthy:      'bg-emerald-50 text-emerald-700 border-emerald-100',
  unhealthy:    'bg-red-50 text-red-700 border-red-100',
  unknown:      'bg-slate-50 text-slate-500 border-slate-100',
  unconfigured: 'bg-amber-50 text-amber-700 border-amber-100',
}

const STATUS_ICON = {
  healthy:      'fa-circle-check text-emerald-500',
  unhealthy:    'fa-circle-xmark text-red-500',
  unknown:      'fa-circle-question text-slate-400',
  unconfigured: 'fa-circle-exclamation text-amber-500',
}

const TRANSPORT_ICON = {
  stdio:      'fa-terminal',
  http:       'fa-globe',
  sse:        'fa-stream',
  websocket:  'fa-bolt',
}

export default function Mcp() {
  const [servers, setServers] = useState([])
  const [loading, setLoading] = useState(true)
  const [error, setError] = useState('')
  const [editing, setEditing] = useState(null)  // null | 'new' | server
  const [busy, setBusy] = useState(false)
  const [msg, setMsg] = useState('')

  async function load() {
    setLoading(true)
    setError('')
    try {
      const r = await api.get('/api/v1/mcp/servers?limit=200')
      setServers(r.items || [])
    } catch (e) {
      setError(String(e.message || e))
    } finally {
      setLoading(false)
    }
  }

  useEffect(() => { load() }, [])

  const totalTools = servers.reduce((acc, s) => acc + (Array.isArray(s.tools) ? s.tools.length : 0), 0)
  const healthyCount = servers.filter(s => s.status === 'healthy').length

  async function checkHealth(serverId) {
    setBusy(true); setMsg('')
    try {
      const r = await api.post(`/api/v1/mcp/servers/${serverId}/check`, {})
      setMsg(`✅ health check → ${r.currentStatus}${r.lastError ? ': ' + r.lastError : ''}`)
      await load()
    } catch (e) {
      setMsg(`❌ check 失败:${e.message || e}`)
    } finally {
      setBusy(false)
    }
  }

  return (
    <div className="max-w-6xl space-y-4">
      <div className="flex items-center justify-between">
        <div>
          <h1 className="text-xl font-bold mb-1">{TITLE}</h1>
          <p className="text-slate-500 text-sm">{DESC}</p>
        </div>
        <div className="flex gap-2">
          <button onClick={() => setEditing('new')}
                  className="inline-flex items-center gap-2 px-4 py-2 bg-brand-500 hover:bg-brand-600 text-white rounded-lg text-sm">
            <i className="fa-solid fa-plus" /> 新建 MCP
          </button>
          <button onClick={load}
                  className="px-3 py-1.5 text-slate-500 hover:text-brand-500 text-sm border border-slate-200 rounded-lg">
            <i className="fa-solid fa-rotate mr-1" /> 刷新
          </button>
        </div>
      </div>

      <div className="grid grid-cols-3 gap-4">
        <Stat label="已配置 server" value={servers.length} icon="fa-server" color="brand" />
        <Stat label="健康" value={healthyCount} icon="fa-circle-check" color="emerald" />
        <Stat label="已注册 tools" value={totalTools} icon="fa-toolbox" color="violet" />
      </div>

      {msg && (
        <div className="bg-sky-50 border border-sky-200 text-sky-800 rounded-lg px-4 py-2 text-sm">{msg}</div>
      )}

      <div className="bg-white rounded-xl border border-slate-200 overflow-hidden">
        {error ? (
          <div className="px-5 py-8 text-center text-red-600 text-sm">加载失败:{error}</div>
        ) : loading ? (
          <div className="px-5 py-12 text-center text-slate-400 text-sm">加载中…</div>
        ) : servers.length === 0 ? (
          <div className="px-5 py-10 text-center text-slate-400 text-sm">
            暂无 MCP server · 点右上角「新建 MCP」开始
          </div>
        ) : (
          <table className="w-full text-sm">
            <thead className="bg-slate-50 text-slate-500 text-xs uppercase">
              <tr>
                <th className="text-left px-5 py-2 font-medium">name</th>
                <th className="text-left px-5 py-2 font-medium">display</th>
                <th className="text-left px-5 py-2 font-medium">transport</th>
                <th className="text-left px-5 py-2 font-medium">url</th>
                <th className="text-right px-5 py-2 font-medium">tools</th>
                <th className="text-left px-5 py-2 font-medium">status</th>
                <th className="text-left px-5 py-2 font-medium">last check</th>
                <th className="text-right px-5 py-2 font-medium">操作</th>
              </tr>
            </thead>
            <tbody className="divide-y divide-slate-100">
              {servers.map(s => (
                <tr key={s.id} className="hover:bg-slate-50">
                  <td className="px-5 py-3 font-mono text-xs text-slate-800">{s.name}</td>
                  <td className="px-5 py-3 text-slate-700">{s.displayName}</td>
                  <td className="px-5 py-3 text-slate-600 text-xs">
                    <i className={`fa-solid ${TRANSPORT_ICON[s.transport] || 'fa-question'} mr-1 text-slate-400`} />
                    {s.transport}
                  </td>
                  <td className="px-5 py-3 text-slate-500 text-xs font-mono max-w-[14rem] truncate" title={s.url}>
                    {s.url || '—'}
                  </td>
                  <td className="px-5 py-3 text-right text-slate-700">
                    {Array.isArray(s.tools) ? s.tools.length : 0}
                  </td>
                  <td className="px-5 py-3">
                    <span className={`inline-flex items-center gap-1 px-2 py-0.5 text-xs rounded border ${STATUS_PALETTE[s.status] || STATUS_PALETTE.unknown}`}>
                      <i className={`fa-solid ${STATUS_ICON[s.status] || STATUS_ICON.unknown}`} />
                      {s.status}
                    </span>
                    {!s.enabled && (
                      <span className="ml-1 inline-block px-2 py-0.5 text-xs rounded border bg-slate-100 text-slate-500 border-slate-200">
                        禁用
                      </span>
                    )}
                  </td>
                  <td className="px-5 py-3 text-slate-500 text-xs">
                    {s.lastCheckAt
                      ? <span title={s.lastError || ''}>{new Date(s.lastCheckAt).toLocaleString()}</span>
                      : '—'}
                  </td>
                  <td className="px-5 py-3 text-right whitespace-nowrap">
                    <button onClick={() => checkHealth(s.id)} disabled={busy}
                            className="px-2 py-1 text-xs text-sky-600 hover:bg-sky-50 rounded disabled:opacity-50"
                            title="health check">
                      <i className="fa-solid fa-stethoscope" />
                    </button>
                    <button onClick={() => setEditing(s)}
                            className="ml-1 px-2 py-1 text-xs text-brand-600 hover:bg-brand-50 rounded">
                      <i className="fa-solid fa-pen" />
                    </button>
                    <button onClick={async () => {
                      if (!confirm(`确认删除 ${s.name}?`)) return
                      try {
                        await api.del(`/api/v1/mcp/servers/${s.id}`)
                        await load()
                      } catch (e) { alert('删除失败:' + e.message) }
                    }} className="ml-1 px-2 py-1 text-xs text-red-600 hover:bg-red-50 rounded">
                      <i className="fa-solid fa-trash" />
                    </button>
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        )}
      </div>

      {editing && (
        <McpEditor server={editing === 'new' ? null : editing}
                   onClose={() => setEditing(null)}
                   onSaved={async () => { setEditing(null); await load() }} />
      )}
    </div>
  )
}

function McpEditor({ server, onClose, onSaved }) {
  const isNew = !server
  const [name, setName] = useState(server?.name || '')
  const [displayName, setDisplayName] = useState(server?.displayName || '')
  const [description, setDescription] = useState(server?.description || '')
  const [transport, setTransport] = useState(server?.transport || 'http')
  const [url, setUrl] = useState(server?.url || '')
  const [toolsText, setToolsText] = useState(
    Array.isArray(server?.tools)
      ? server.tools.map(t => `${t.name}: ${t.description || ''}`).join('\n')
      : ''
  )
  const [envText, setEnvText] = useState(
    server?.envConfig ? JSON.stringify(server.envConfig, null, 2) : ''
  )
  const [enabled, setEnabled] = useState(server?.enabled !== false)

  async function save() {
    if (!name.trim()) { alert('name 不能为空'); return }
    const tools = toolsText.trim()
      ? toolsText.split('\n').map(line => {
          const [n, ...rest] = line.split(':')
          return { name: n.trim(), description: rest.join(':').trim() }
        }).filter(t => t.name)
      : []
    let envConfig = null
    if (envText.trim()) {
      try { envConfig = JSON.parse(envText) }
      catch { alert('envConfig 不是合法 JSON'); return }
    }
    const body = {
      name: name.trim(), displayName: displayName.trim() || name.trim(),
      description, transport,
      url: transport === 'stdio' ? null : (url.trim() || null),
      tools, envConfig, enabled,
    }
    try {
      if (isNew) {
        await api.post('/api/v1/mcp/servers', body)
      } else {
        await api.put(`/api/v1/mcp/servers/${server.id}`, body)
      }
      onSaved()
    } catch (e) {
      alert('保存失败:' + (e.message || e))
    }
  }

  return (
    <div className="fixed inset-0 bg-slate-900/40 flex items-center justify-center z-50 p-4"
         onClick={onClose}>
      <div className="bg-white rounded-xl shadow-xl max-w-2xl w-full max-h-[90vh] overflow-y-auto"
           onClick={e => e.stopPropagation()}>
        <div className="px-6 py-4 border-b border-slate-100 flex items-center justify-between">
          <h3 className="text-lg font-semibold text-slate-800">
            {isNew ? '新建 MCP server' : `编辑 MCP — ${server.name}`}
          </h3>
          <button onClick={onClose} className="text-slate-400 hover:text-slate-600">
            <i className="fa-solid fa-xmark" />
          </button>
        </div>
        <div className="px-6 py-5 space-y-4">
          <div className="grid grid-cols-2 gap-3">
            <Field label="name *" hint="唯一标识">
              <input value={name} onChange={e => setName(e.target.value)} disabled={!isNew}
                     className="w-full px-3 py-2 text-sm border border-slate-200 rounded-lg font-mono disabled:bg-slate-100" />
            </Field>
            <Field label="displayName">
              <input value={displayName} onChange={e => setDisplayName(e.target.value)}
                     className="w-full px-3 py-2 text-sm border border-slate-200 rounded-lg" />
            </Field>
          </div>
          <Field label="description">
            <input value={description} onChange={e => setDescription(e.target.value)}
                   className="w-full px-3 py-2 text-sm border border-slate-200 rounded-lg" />
          </Field>
          <div className="grid grid-cols-2 gap-3">
            <Field label="transport">
              <select value={transport} onChange={e => setTransport(e.target.value)}
                      className="w-full px-3 py-2 text-sm border border-slate-200 rounded-lg">
                <option value="http">http</option>
                <option value="sse">sse</option>
                <option value="stdio">stdio</option>
                <option value="websocket">websocket</option>
              </select>
            </Field>
            <Field label="url" hint="stdio 模式留空">
              <input value={url} onChange={e => setUrl(e.target.value)}
                     disabled={transport === 'stdio'}
                     placeholder="http://localhost:3000"
                     className="w-full px-3 py-2 text-sm border border-slate-200 rounded-lg font-mono disabled:bg-slate-100" />
            </Field>
          </div>
          <Field label="tools" hint="每行一个: tool_name: description">
            <textarea value={toolsText} onChange={e => setToolsText(e.target.value)} rows={5}
                      placeholder={'create_issue: 创建 Jira 工单\nlist_repos: 列出 GitHub 仓库'}
                      className="w-full px-3 py-2 text-sm border border-slate-200 rounded-lg font-mono" />
          </Field>
          <Field label="envConfig (JSON,stdio 模式用)">
            <textarea value={envText} onChange={e => setEnvText(e.target.value)} rows={3}
                      placeholder='{"command": "npx", "args": ["-y", "@modelcontextprotocol/server-github"]}'
                      className="w-full px-3 py-2 text-sm border border-slate-200 rounded-lg font-mono" />
          </Field>
          <label className="flex items-center gap-2 text-sm text-slate-700">
            <input type="checkbox" checked={enabled} onChange={e => setEnabled(e.target.checked)}
                   className="rounded border-slate-300" />
            启用
          </label>
        </div>
        <div className="px-6 py-4 border-t border-slate-100 flex items-center justify-end gap-2">
          <button onClick={onClose}
                  className="px-4 py-2 text-sm text-slate-600 hover:bg-slate-100 rounded-lg">
            取消
          </button>
          <button onClick={save}
                  className="px-4 py-2 text-sm bg-brand-500 hover:bg-brand-600 text-white rounded-lg">
            <i className="fa-solid fa-check mr-1" /> 保存
          </button>
        </div>
      </div>
    </div>
  )
}

function Field({ label, hint, children }) {
  return (
    <label className="block">
      <div className="text-xs font-medium text-slate-700 mb-1">{label}</div>
      {children}
      {hint && <div className="text-xs text-slate-400 mt-1">{hint}</div>}
    </label>
  )
}

function Stat({ label, value, icon, color }) {
  const palette = {
    brand:   'bg-brand-50 text-brand-600 border-brand-100',
    emerald: 'bg-emerald-50 text-emerald-600 border-emerald-100',
    violet:  'bg-violet-50 text-violet-600 border-violet-100',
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