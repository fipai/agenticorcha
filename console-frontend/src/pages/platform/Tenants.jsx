import { useState, useMemo } from 'react'
import { api } from '../../services/api'
import { useApi } from '../../hooks/useApi'
import { Loading } from '../../components/common/Loading'
import { ErrorState } from '../../components/common/ErrorState'
import { InlineMessage } from '../../components/common/InlineMessage'

const TITLE = '🏢 租户管理'
const DESC = '独立 tenants 表 — 含 plan / 配额 / SSO 配置 / 计费联系人(P2-4)'

const PLAN_PALETTE = {
  free:       'bg-slate-50 text-slate-700 border-slate-100',
  starter:    'bg-sky-50 text-sky-700 border-sky-100',
  pro:        'bg-violet-50 text-violet-700 border-violet-100',
  enterprise: 'bg-amber-50 text-amber-700 border-amber-100',
}

const STATUS_PALETTE = {
  active:    'bg-emerald-50 text-emerald-700 border-emerald-100',
  suspended: 'bg-red-50 text-red-700 border-red-100',
  deleted:   'bg-slate-100 text-slate-500 border-slate-200',
}

export default function Tenants() {
  const [keyword, setKeyword] = useState('')
  const [planFilter, setPlanFilter] = useState('')
  const [editing, setEditing] = useState(null)  // null | 'new' | tenant object
  const [busy, setBusy] = useState(false)
  const [msg, setMsg] = useState('')
  const [msgKind, setMsgKind] = useState('info')

  const path = useMemo(() => {
    const qs = new URLSearchParams({ limit: '200' })
    if (planFilter) qs.set('plan', planFilter)
    return `/api/v1/tenants?${qs}`
  }, [planFilter])

  const { data, loading, error, reload } = useApi(path, [path])
  const tenants = data?.items || []

  function load() { reload() }
  function setMsgWith(kind, text) { setMsg(text); setMsgKind(kind) }

  const filtered = tenants.filter(t => {
    if (!keyword) return true
    const k = keyword.toLowerCase()
    return t.name.toLowerCase().includes(k) ||
           (t.displayName || '').toLowerCase().includes(k) ||
           (t.billingEmail || '').toLowerCase().includes(k)
  })

  const stats = {
    total: tenants.length,
    active: tenants.filter(t => t.status === 'active').length,
    enterprise: tenants.filter(t => t.plan === 'enterprise').length,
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
            <i className="fa-solid fa-plus" /> 新建租户
          </button>
          <button onClick={load}
                  className="px-3 py-1.5 text-slate-500 hover:text-brand-500 text-sm border border-slate-200 rounded-lg">
            <i className="fa-solid fa-rotate mr-1" /> 刷新
          </button>
        </div>
      </div>

      <div className="grid grid-cols-3 gap-4">
        <Stat label="租户总数" value={stats.total} icon="fa-building" color="brand" />
        <Stat label="活跃租户" value={stats.active} icon="fa-circle-check" color="emerald" />
        <Stat label="Enterprise" value={stats.enterprise} icon="fa-crown" color="amber" />
      </div>

      <div className="bg-white rounded-xl border border-slate-200 overflow-hidden">
        <div className="px-5 py-3 border-b border-slate-100 flex items-center gap-3 flex-wrap">
          <div className="flex-1 max-w-sm relative">
            <i className="fa-solid fa-search absolute left-3 top-1/2 -translate-y-1/2 text-slate-400 text-sm" />
            <input type="text" placeholder="搜索 name / display / email"
                   value={keyword}
                   onChange={e => setKeyword(e.target.value)}
                   className="w-full pl-9 pr-3 py-2 text-sm border border-slate-200 rounded-lg focus:outline-none focus:ring-2 focus:ring-brand-200" />
          </div>
          <select value={planFilter} onChange={e => setPlanFilter(e.target.value)}
                  className="px-2 py-1 text-sm border border-slate-200 rounded-lg">
            <option value="">全部 plan</option>
            <option value="free">free</option>
            <option value="starter">starter</option>
            <option value="pro">pro</option>
            <option value="enterprise">enterprise</option>
          </select>
          <div className="text-xs text-slate-500">共 {filtered.length} 个</div>
        </div>

        {error ? (
          <div className="px-5 py-4"><ErrorState error={`加载失败:${error}`} onRetry={reload} /></div>
        ) : loading ? (
          <Loading className="px-5 py-12" />
        ) : (
          <table className="w-full text-sm">
            <thead className="bg-slate-50 text-slate-500 text-xs uppercase">
              <tr>
                <th className="text-left px-5 py-2 font-medium">name</th>
                <th className="text-left px-5 py-2 font-medium">display</th>
                <th className="text-left px-5 py-2 font-medium">plan</th>
                <th className="text-left px-5 py-2 font-medium">status</th>
                <th className="text-left px-5 py-2 font-medium">quota</th>
                <th className="text-left px-5 py-2 font-medium">billing</th>
                <th className="text-left px-5 py-2 font-medium">contact</th>
                <th className="text-right px-5 py-2 font-medium">操作</th>
              </tr>
            </thead>
            <tbody className="divide-y divide-slate-100">
              {filtered.map(t => (
                <tr key={t.id} className="hover:bg-slate-50">
                  <td className="px-5 py-3 font-mono text-xs text-slate-800">{t.name}</td>
                  <td className="px-5 py-3 text-slate-700">{t.displayName}</td>
                  <td className="px-5 py-3">
                    <span className={`inline-block px-2 py-0.5 text-xs rounded border ${PLAN_PALETTE[t.plan] || PLAN_PALETTE.free}`}>
                      {t.plan}
                    </span>
                  </td>
                  <td className="px-5 py-3">
                    <span className={`inline-block px-2 py-0.5 text-xs rounded border ${STATUS_PALETTE[t.status] || STATUS_PALETTE.active}`}>
                      {t.status}
                    </span>
                  </td>
                  <td className="px-5 py-3 text-slate-500 text-xs font-mono max-w-[10rem] truncate" title={JSON.stringify(t.quotaConfig)}>
                    {t.quotaConfig ? Object.entries(t.quotaConfig).map(([k, v]) => `${k}=${v}`).join(' · ') : '—'}
                  </td>
                  <td className="px-5 py-3 text-slate-500 text-xs">{t.billingEmail || '—'}</td>
                  <td className="px-5 py-3 text-slate-500 text-xs">{t.contactName || '—'}</td>
                  <td className="px-5 py-3 text-right">
                    <button onClick={() => setEditing(t)}
                            className="px-2 py-1 text-xs text-brand-600 hover:bg-brand-50 rounded">
                      <i className="fa-solid fa-pen" /> 编辑
                    </button>
                    <button onClick={async () => {
                      if (!confirm(`确认删除租户 ${t.name}?`)) return
                      try {
                        await api.del(`/api/v1/tenants/${t.id}`)
                        await load()
                      } catch (e) { alert('删除失败:' + e.message) }
                    }} className="ml-1 px-2 py-1 text-xs text-red-600 hover:bg-red-50 rounded">
                      <i className="fa-solid fa-trash" />
                    </button>
                  </td>
                </tr>
              ))}
              {filtered.length === 0 && (
                <tr><td colSpan="8" className="px-5 py-10 text-center text-slate-400">
                  暂无租户 · 点右上角「新建租户」开始
                </td></tr>
              )}
            </tbody>
          </table>
        )}
      </div>

      {msg && <InlineMessage kind={msgKind}>{msg}</InlineMessage>}

      {editing && (
        <TenantEditor tenant={editing === 'new' ? null : editing}
                      onClose={() => setEditing(null)}
                      onSaved={async () => { setEditing(null); await load() }}
                      setBusy={setBusy}
                      setMsg={setMsgWith} />
      )}
    </div>
  )
}

function TenantEditor({ tenant, onClose, onSaved, setBusy, setMsg }) {
  const isNew = !tenant
  const [name, setName] = useState(tenant?.name || '')
  const [displayName, setDisplayName] = useState(tenant?.displayName || '')
  const [plan, setPlan] = useState(tenant?.plan || 'free')
  const [status, setStatus] = useState(tenant?.status || 'active')
  const [billingEmail, setBillingEmail] = useState(tenant?.billingEmail || '')
  const [contactName, setContactName] = useState(tenant?.contactName || '')
  const [contactPhone, setContactPhone] = useState(tenant?.contactPhone || '')
  const [quotaTokens, setQuotaTokens] = useState(tenant?.quotaConfig?.tokens_per_day || '')
  const [quotaAgents, setQuotaAgents] = useState(tenant?.quotaConfig?.agents_max || '')
  const [ssoProvider, setSsoProvider] = useState(tenant?.ssoConfig?.provider || '')
  const [note, setNote] = useState(tenant?.note || '')

  async function save() {
    if (!name.trim()) { alert('name 不能为空'); return }
    setBusy(true); setMsg('')
    try {
      const quotaConfig = (quotaTokens || quotaAgents)
        ? { tokens_per_day: Number(quotaTokens) || 0, agents_max: Number(quotaAgents) || 0 }
        : null
      const ssoConfig = ssoProvider ? { provider: ssoProvider } : null
      const body = {
        name: name.trim(), displayName: displayName.trim() || name.trim(),
        plan, status, billingEmail: billingEmail || null,
        contactName: contactName || null, contactPhone: contactPhone || null,
        quotaConfig, ssoConfig, note: note || null,
      }
      if (isNew) {
        await api.post('/api/v1/tenants', body)
        setMsg(`✅ 已创建租户 ${body.name}`)
      } else {
        await api.put(`/api/v1/tenants/${tenant.id}`, body)
        setMsg(`✅ 已更新租户 ${body.name}`)
      }
      onSaved()
    } catch (e) {
      alert('保存失败:' + (e.message || e))
    } finally {
      setBusy(false)
    }
  }

  return (
    <div className="fixed inset-0 bg-slate-900/40 flex items-center justify-center z-50 p-4"
         onClick={onClose}>
      <div className="bg-white rounded-xl shadow-xl max-w-lg w-full max-h-[90vh] overflow-y-auto"
           onClick={e => e.stopPropagation()}>
        <div className="px-6 py-4 border-b border-slate-100 flex items-center justify-between">
          <h3 className="text-lg font-semibold text-slate-800">
            {isNew ? '新建租户' : `编辑租户 — ${tenant.name}`}
          </h3>
          <button onClick={onClose}
                  className="text-slate-400 hover:text-slate-600">
            <i className="fa-solid fa-xmark" />
          </button>
        </div>
        <div className="px-6 py-5 space-y-4">
          <Field label="name *" hint="唯一标识,小写字母+数字+横线">
            <input value={name} onChange={e => setName(e.target.value)} disabled={!isNew}
                   className="w-full px-3 py-2 text-sm border border-slate-200 rounded-lg font-mono disabled:bg-slate-100" />
          </Field>
          <Field label="displayName">
            <input value={displayName} onChange={e => setDisplayName(e.target.value)}
                   className="w-full px-3 py-2 text-sm border border-slate-200 rounded-lg" />
          </Field>
          <div className="grid grid-cols-2 gap-3">
            <Field label="plan">
              <select value={plan} onChange={e => setPlan(e.target.value)}
                      className="w-full px-3 py-2 text-sm border border-slate-200 rounded-lg">
                <option value="free">free</option>
                <option value="starter">starter</option>
                <option value="pro">pro</option>
                <option value="enterprise">enterprise</option>
              </select>
            </Field>
            <Field label="status">
              <select value={status} onChange={e => setStatus(e.target.value)}
                      className="w-full px-3 py-2 text-sm border border-slate-200 rounded-lg">
                <option value="active">active</option>
                <option value="suspended">suspended</option>
                <option value="deleted">deleted</option>
              </select>
            </Field>
          </div>
          <div className="grid grid-cols-2 gap-3">
            <Field label="tokens/day">
              <input type="number" value={quotaTokens} onChange={e => setQuotaTokens(e.target.value)}
                     className="w-full px-3 py-2 text-sm border border-slate-200 rounded-lg" />
            </Field>
            <Field label="agents max">
              <input type="number" value={quotaAgents} onChange={e => setQuotaAgents(e.target.value)}
                     className="w-full px-3 py-2 text-sm border border-slate-200 rounded-lg" />
            </Field>
          </div>
          <div className="grid grid-cols-2 gap-3">
            <Field label="billing email">
              <input value={billingEmail} onChange={e => setBillingEmail(e.target.value)}
                     className="w-full px-3 py-2 text-sm border border-slate-200 rounded-lg" />
            </Field>
            <Field label="contact name">
              <input value={contactName} onChange={e => setContactName(e.target.value)}
                     className="w-full px-3 py-2 text-sm border border-slate-200 rounded-lg" />
            </Field>
          </div>
          <Field label="contact phone">
            <input value={contactPhone} onChange={e => setContactPhone(e.target.value)}
                   className="w-full px-3 py-2 text-sm border border-slate-200 rounded-lg" />
          </Field>
          <Field label="SSO provider">
            <select value={ssoProvider} onChange={e => setSsoProvider(e.target.value)}
                    className="w-full px-3 py-2 text-sm border border-slate-200 rounded-lg">
              <option value="">不启用</option>
              <option value="oidc">OIDC</option>
              <option value="saml">SAML</option>
              <option value="ldap">LDAP</option>
            </select>
          </Field>
          <Field label="note">
            <textarea value={note} onChange={e => setNote(e.target.value)} rows={2}
                      className="w-full px-3 py-2 text-sm border border-slate-200 rounded-lg" />
          </Field>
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