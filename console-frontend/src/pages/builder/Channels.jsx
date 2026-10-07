import { useState, useMemo } from 'react'
import { api } from '../../services/api'
import { useApi } from '../../hooks/useApi'
import { Loading } from '../../components/common/Loading'
import { ErrorState } from '../../components/common/ErrorState'

const TITLE = '🔌 消息通道'
const DESC = 'Agent 输出触达渠道 — webhook / email / slack / wecom / dingtalk(P2-6)'

const TYPE_ICON = {
  webhook:  'fa-globe',
  email:    'fa-envelope',
  slack:    'fa-slack',
  wecom:    'fa-comment',
  dingtalk: 'fa-bell',
  feishu:   'fa-paper-plane',
  sms:      'fa-mobile',
}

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

export default function Channels() {
  const [keyword, setKeyword] = useState('')
  const [typeFilter, setTypeFilter] = useState('')
  const [editing, setEditing] = useState(null)
  const [busy, setBusy] = useState(false)
  const [msg, setMsg] = useState('')

  const channelsPath = useMemo(() => {
    const qs = new URLSearchParams({ limit: '200' })
    if (typeFilter) qs.set('type', typeFilter)
    return `/api/v1/channels?${qs}`
  }, [typeFilter])

  const { data: channelsData, loading: chLoading, error: chError, reload: chReload } = useApi(channelsPath, [channelsPath])
  const { data: agentsData, loading: agLoading } = useApi('/api/v1/agents?page=1&pageSize=100', [])

  const loading = chLoading || agLoading
  const error = chError
  const channels = channelsData?.items || []
  const agents = Array.isArray(agentsData) ? agentsData : (agentsData?.items || [])

  function load() { chReload() }

  const filtered = channels.filter(c => {
    if (!keyword) return true
    const k = keyword.toLowerCase()
    return c.name.toLowerCase().includes(k) ||
           (c.displayName || '').toLowerCase().includes(k)
  })

  async function checkHealth(channelId) {
    setBusy(true); setMsg('')
    try {
      const r = await api.post(`/api/v1/channels/${channelId}/check`, {})
      setMsg(`✅ check → ${r.currentStatus}${r.lastError ? ': ' + r.lastError : ''}`)
      await load()
    } catch (e) {
      setMsg(`❌ check 失败:${e.message || e}`)
    } finally {
      setBusy(false)
    }
  }

  const stats = {
    total: channels.length,
    enabled: channels.filter(c => c.enabled).length,
    healthy: channels.filter(c => c.status === 'healthy').length,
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
            <i className="fa-solid fa-plus" /> 新建通道
          </button>
          <button onClick={load}
                  className="px-3 py-1.5 text-slate-500 hover:text-brand-500 text-sm border border-slate-200 rounded-lg">
            <i className="fa-solid fa-rotate mr-1" /> 刷新
          </button>
        </div>
      </div>

      <div className="grid grid-cols-3 gap-4">
        <Stat label="通道总数" value={stats.total} icon="fa-plug" color="brand" />
        <Stat label="启用中" value={stats.enabled} icon="fa-toggle-on" color="emerald" />
        <Stat label="健康" value={stats.healthy} icon="fa-circle-check" color="amber" />
      </div>

      {msg && (
        <div className="bg-sky-50 border border-sky-200 text-sky-800 rounded-lg px-4 py-2 text-sm">{msg}</div>
      )}

      <div className="bg-white rounded-xl border border-slate-200 overflow-hidden">
        <div className="px-5 py-3 border-b border-slate-100 flex items-center gap-3 flex-wrap">
          <div className="flex-1 max-w-sm relative">
            <i className="fa-solid fa-search absolute left-3 top-1/2 -translate-y-1/2 text-slate-400 text-sm" />
            <input type="text" placeholder="搜索 name / display"
                   value={keyword}
                   onChange={e => setKeyword(e.target.value)}
                   className="w-full pl-9 pr-3 py-2 text-sm border border-slate-200 rounded-lg focus:outline-none focus:ring-2 focus:ring-brand-200" />
          </div>
          <select value={typeFilter} onChange={e => setTypeFilter(e.target.value)}
                  className="px-2 py-1 text-sm border border-slate-200 rounded-lg">
            <option value="">全部类型</option>
            {Object.keys(TYPE_ICON).map(t => <option key={t} value={t}>{t}</option>)}
          </select>
          <div className="text-xs text-slate-500">共 {filtered.length} 条</div>
        </div>

        {error ? (
          <div className="px-5 py-4"><ErrorState error={`加载失败:${error}`} onRetry={chReload} /></div>
        ) : loading ? (
          <Loading className="px-5 py-12" />
        ) : filtered.length === 0 ? (
          <div className="px-5 py-10 text-center text-slate-400 text-sm">
            暂无通道 · 点右上角「新建通道」开始
          </div>
        ) : (
          <table className="w-full text-sm">
            <thead className="bg-slate-50 text-slate-500 text-xs uppercase">
              <tr>
                <th className="text-left px-5 py-2 font-medium">name</th>
                <th className="text-left px-5 py-2 font-medium">display</th>
                <th className="text-left px-5 py-2 font-medium">type</th>
                <th className="text-left px-5 py-2 font-medium">config</th>
                <th className="text-left px-5 py-2 font-medium">agents</th>
                <th className="text-left px-5 py-2 font-medium">status</th>
                <th className="text-right px-5 py-2 font-medium">操作</th>
              </tr>
            </thead>
            <tbody className="divide-y divide-slate-100">
              {filtered.map(c => (
                <tr key={c.id} className="hover:bg-slate-50">
                  <td className="px-5 py-3 font-mono text-xs text-slate-800">{c.name}</td>
                  <td className="px-5 py-3 text-slate-700">{c.displayName}</td>
                  <td className="px-5 py-3 text-slate-600 text-xs">
                    <i className={`fa-solid ${TYPE_ICON[c.type] || 'fa-question'} mr-1 text-slate-400`} />
                    {c.type}
                  </td>
                  <td className="px-5 py-3 text-slate-500 text-xs font-mono max-w-[12rem] truncate" title={JSON.stringify(c.config)}>
                    {c.config && Object.keys(c.config).length
                      ? Object.entries(c.config).slice(0, 2).map(([k, v]) => `${k}=${String(v).slice(0, 20)}`).join(' · ')
                      : '—'}
                  </td>
                  <td className="px-5 py-3 text-xs">
                    {Array.isArray(c.agents) && c.agents.length > 0 ? (
                      <div className="flex flex-wrap gap-1">
                        {c.agents.slice(0, 3).map(a => (
                          <span key={a} className="px-1.5 py-0.5 bg-slate-100 text-slate-600 rounded font-mono">
                            {a}
                          </span>
                        ))}
                        {c.agents.length > 3 && <span className="text-slate-400">+{c.agents.length - 3}</span>}
                      </div>
                    ) : <span className="text-slate-400">—</span>}
                  </td>
                  <td className="px-5 py-3">
                    <span className={`inline-flex items-center gap-1 px-2 py-0.5 text-xs rounded border ${STATUS_PALETTE[c.status] || STATUS_PALETTE.unknown}`}>
                      <i className={`fa-solid ${STATUS_ICON[c.status] || STATUS_ICON.unknown}`} />
                      {c.status}
                    </span>
                    {!c.enabled && (
                      <span className="ml-1 inline-block px-2 py-0.5 text-xs rounded border bg-slate-100 text-slate-500 border-slate-200">
                        禁用
                      </span>
                    )}
                  </td>
                  <td className="px-5 py-3 text-right whitespace-nowrap">
                    <button onClick={() => checkHealth(c.id)} disabled={busy}
                            className="px-2 py-1 text-xs text-sky-600 hover:bg-sky-50 rounded disabled:opacity-50"
                            title="health check">
                      <i className="fa-solid fa-stethoscope" />
                    </button>
                    <button onClick={() => setEditing(c)}
                            className="ml-1 px-2 py-1 text-xs text-brand-600 hover:bg-brand-50 rounded">
                      <i className="fa-solid fa-pen" />
                    </button>
                    <button onClick={async () => {
                      if (!confirm(`确认删除 ${c.name}?`)) return
                      try {
                        await api.del(`/api/v1/channels/${c.id}`)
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
        <ChannelEditor channel={editing === 'new' ? null : editing}
                       agents={agents}
                       onClose={() => setEditing(null)}
                       onSaved={async () => { setEditing(null); await load() }} />
      )}
    </div>
  )
}

function ChannelEditor({ channel, agents, onClose, onSaved }) {
  const isNew = !channel
  const [name, setName] = useState(channel?.name || '')
  const [displayName, setDisplayName] = useState(channel?.displayName || '')
  const [type, setType] = useState(channel?.type || 'webhook')
  const [configText, setConfigText] = useState(
    channel?.config ? JSON.stringify(channel.config, null, 2) : '{"url": ""}'
  )
  const [selectedAgents, setSelectedAgents] = useState(channel?.agents || [])
  const [enabled, setEnabled] = useState(channel?.enabled !== false)
  const [note, setNote] = useState(channel?.note || '')

  function toggleAgent(a) {
    setSelectedAgents(prev => prev.includes(a) ? prev.filter(x => x !== a) : [...prev, a])
  }

  async function save() {
    if (!name.trim()) { alert('name 不能为空'); return }
    let config = null
    try { config = configText.trim() ? JSON.parse(configText) : {} }
    catch { alert('config 不是合法 JSON'); return }
    const body = {
      name: name.trim(), displayName: displayName.trim() || name.trim(),
      type, config, agents: selectedAgents, enabled, note,
    }
    try {
      if (isNew) {
        await api.post('/api/v1/channels', body)
      } else {
        await api.put(`/api/v1/channels/${channel.id}`, body)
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
            {isNew ? '新建通道' : `编辑通道 — ${channel.name}`}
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
            <Field label="type">
              <select value={type} onChange={e => setType(e.target.value)}
                      className="w-full px-3 py-2 text-sm border border-slate-200 rounded-lg">
                {Object.keys(TYPE_ICON).map(t => <option key={t} value={t}>{t}</option>)}
              </select>
            </Field>
          </div>
          <Field label="displayName">
            <input value={displayName} onChange={e => setDisplayName(e.target.value)}
                   className="w-full px-3 py-2 text-sm border border-slate-200 rounded-lg" />
          </Field>
          <Field label="config (JSON)" hint="webhook: {url}; slack: {token, channel}; email: {smtp, from, to}">
            <textarea value={configText} onChange={e => setConfigText(e.target.value)} rows={4}
                      className="w-full px-3 py-2 text-sm border border-slate-200 rounded-lg font-mono" />
          </Field>
          <Field label="关联 Agent" hint="被勾选的 agent 输出会投递到本通道">
            <div className="border border-slate-200 rounded-lg p-3 max-h-40 overflow-y-auto">
              <div className="grid grid-cols-2 gap-2">
                {agents.map(a => {
                  const an = a.name || a.id
                  const checked = selectedAgents.includes(an)
                  return (
                    <label key={an} className="flex items-center gap-2 text-sm cursor-pointer hover:bg-slate-50 px-2 py-1 rounded">
                      <input type="checkbox" checked={checked} onChange={() => toggleAgent(an)}
                             className="rounded border-slate-300" />
                      <span className="text-slate-700">{an}</span>
                    </label>
                  )
                })}
              </div>
              {agents.length === 0 && (
                <div className="text-xs text-slate-400 text-center py-2">暂无 agent</div>
              )}
            </div>
          </Field>
          <Field label="note">
            <input value={note} onChange={e => setNote(e.target.value)}
                   className="w-full px-3 py-2 text-sm border border-slate-200 rounded-lg" />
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
    amber:   'bg-amber-50 text-amber-700 border-amber-100',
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