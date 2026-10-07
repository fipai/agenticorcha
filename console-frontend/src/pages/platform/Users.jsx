import { useEffect, useState } from 'react'
import { api } from '../../services/api'

const TITLE = '👤 用户管理'
const DESC = '管理平台用户 — 多租户 / 角色 / 状态'

const EMPTY_FORM = {
  username: '',
  email: '',
  rolesText: 'member',
  status: 'active',
}

function StatusBadge({ status }) {
  const map = {
    active:    'bg-emerald-50 text-emerald-700 border-emerald-100',
    inactive:  'bg-slate-50 text-slate-500 border-slate-200',
    suspended: 'bg-red-50 text-red-700 border-red-100',
    invited:   'bg-amber-50 text-amber-700 border-amber-100',
  }
  const cls = map[status] || map.inactive
  return <span className={`inline-block px-2 py-0.5 text-xs rounded border ${cls}`}>{status || 'unknown'}</span>
}

function RoleBadges({ roles }) {
  if (!Array.isArray(roles) || roles.length === 0) return <span className="text-slate-300">—</span>
  return (
    <div className="flex flex-wrap gap-1">
      {roles.map(r => (
        <span key={r} className="inline-block px-2 py-0.5 text-xs rounded border bg-sky-50 text-sky-700 border-sky-100">
          {r}
        </span>
      ))}
    </div>
  )
}

export default function Users() {
  const [data, setData] = useState({ items: [], total: 0 })
  const [loading, setLoading] = useState(true)
  const [error, setError] = useState('')
  const [keyword, setKeyword] = useState('')

  const [modal, setModal] = useState(null)
  const [form, setForm] = useState(EMPTY_FORM)
  const [submitting, setSubmitting] = useState(false)
  const [submitError, setSubmitError] = useState('')

  async function load() {
    setLoading(true)
    setError('')
    try {
      const r = await api.get('/api/v1/users?page=1&pageSize=50')
      setData(r || { items: [], total: 0 })
    } catch (e) {
      setError(String(e.message || e))
    } finally {
      setLoading(false)
    }
  }

  useEffect(() => { load() }, [])

  const filtered = keyword
    ? (data.items || []).filter(u =>
        (u.username || '').includes(keyword) ||
        (u.email || '').includes(keyword) ||
        (u.tenantId || '').includes(keyword))
    : (data.items || [])

  function openCreate() {
    setForm(EMPTY_FORM)
    setSubmitError('')
    setModal('create')
  }

  function openEdit(row) {
    setForm({
      username: row.username || '',
      email: row.email || '',
      rolesText: (row.roles || []).join(', '),
      status: row.status || 'active',
    })
    setSubmitError('')
    setModal(row)
  }

  function closeModal() {
    if (submitting) return
    setModal(null)
    setSubmitError('')
  }

  function update(k, v) { setForm(f => ({ ...f, [k]: v })) }

  async function submit(e) {
    e.preventDefault()
    if (!form.username.trim()) { setSubmitError('用户名必填'); return }
    const isEdit = modal !== 'create'
    const id = isEdit ? (modal.id) : null
    setSubmitting(true)
    setSubmitError('')
    try {
      const roles = form.rolesText.split(/[,\s]+/).filter(Boolean)
      const body = {
        username: form.username.trim(),
        email: form.email.trim(),
        roles,
        status: form.status.trim() || 'active',
      }
      if (isEdit) {
        await api.put(`/api/v1/users/${encodeURIComponent(id)}`, body)
      } else {
        await api.post('/api/v1/users', body)
      }
      setModal(null)
      await load()
    } catch (e) {
      setSubmitError(String(e.message || e))
    } finally {
      setSubmitting(false)
    }
  }

  async function remove(row) {
    const id = row.id
    if (!window.confirm(`确认删除用户「${row.username}」?`)) return
    try {
      await api.del(`/api/v1/users/${encodeURIComponent(id)}`)
      await load()
    } catch (e) {
      alert(`删除失败:${e.message || e}`)
    }
  }

  return (
    <div className="max-w-6xl space-y-4">
      <div className="flex items-center justify-between">
        <div>
          <h1 className="text-xl font-bold mb-1">{TITLE}</h1>
          <p className="text-slate-500 text-sm">{DESC}</p>
        </div>
        <button onClick={openCreate}
                className="inline-flex items-center gap-2 px-4 py-2 bg-brand-500 hover:bg-brand-600 text-white rounded-lg text-sm font-medium shadow-sm">
          <i className="fa-solid fa-plus" /> 新建用户
        </button>
      </div>

      <div className="bg-white rounded-xl border border-slate-200 overflow-hidden">
        <div className="px-5 py-3 border-b border-slate-100 flex items-center gap-3">
          <div className="flex-1 max-w-sm relative">
            <i className="fa-solid fa-search absolute left-3 top-1/2 -translate-y-1/2 text-slate-400 text-sm" />
            <input
              type="text"
              placeholder="搜索 username / email / tenant"
              value={keyword}
              onChange={e => setKeyword(e.target.value)}
              className="w-full pl-9 pr-3 py-2 text-sm border border-slate-200 rounded-lg focus:outline-none focus:ring-2 focus:ring-brand-200"
            />
          </div>
          <div className="text-xs text-slate-500">共 {data.total ?? filtered.length} 条</div>
          <button onClick={load} title="刷新"
                  className="px-2 py-1 text-slate-400 hover:text-brand-500 text-sm">
            <i className="fa-solid fa-rotate" />
          </button>
        </div>

        {error ? (
          <div className="px-5 py-8 text-center text-red-600 text-sm">加载失败:{error}</div>
        ) : loading ? (
          <div className="px-5 py-12 text-center text-slate-400 text-sm">加载中…</div>
        ) : (
          <table className="w-full text-sm">
            <thead className="bg-slate-50 text-slate-500 text-xs uppercase">
              <tr>
                <th className="text-left px-5 py-2 font-medium">username</th>
                <th className="text-left px-5 py-2 font-medium">email</th>
                <th className="text-left px-5 py-2 font-medium">roles</th>
                <th className="text-left px-5 py-2 font-medium">tenant</th>
                <th className="text-left px-5 py-2 font-medium">status</th>
                <th className="text-left px-5 py-2 font-medium">last_login_at</th>
                <th className="text-right px-5 py-2 font-medium">操作</th>
              </tr>
            </thead>
            <tbody className="divide-y divide-slate-100">
              {filtered.map(u => (
                <tr key={u.id} className="hover:bg-slate-50">
                  <td className="px-5 py-3 font-mono text-xs text-slate-800">{u.username || '—'}</td>
                  <td className="px-5 py-3 text-slate-700 text-xs">{u.email || '—'}</td>
                  <td className="px-5 py-3"><RoleBadges roles={u.roles} /></td>
                  <td className="px-5 py-3 text-slate-500 text-xs font-mono">{u.tenantId || '—'}</td>
                  <td className="px-5 py-3"><StatusBadge status={u.status} /></td>
                  <td className="px-5 py-3 text-slate-500 text-xs">
                    {u.lastLoginAt ? new Date(u.lastLoginAt).toLocaleString() : '—'}
                  </td>
                  <td className="px-5 py-3 text-right">
                    <button onClick={() => openEdit(u)}
                            className="px-2 py-1 text-xs text-brand-600 hover:bg-brand-50 rounded">
                      编辑
                    </button>
                    <button onClick={() => remove(u)}
                            className="ml-1 px-2 py-1 text-xs text-red-600 hover:bg-red-50 rounded">
                      删除
                    </button>
                  </td>
                </tr>
              ))}
              {filtered.length === 0 && (
                <tr><td colSpan="7" className="px-5 py-10 text-center text-slate-400">暂无用户</td></tr>
              )}
            </tbody>
          </table>
        )}
      </div>

      <div className="text-xs text-slate-400 px-1">
        数据源:Console Backend <code>platform_users</code> PG 表 (V1 migration)。
      </div>

      {modal !== null && (
        <div className="fixed inset-0 z-50 flex items-center justify-center bg-slate-900/40 backdrop-blur-sm"
             onClick={closeModal}>
          <div className="bg-white rounded-xl shadow-2xl w-full max-w-lg mx-4 overflow-hidden"
               onClick={e => e.stopPropagation()}>
            <div className="px-6 py-4 border-b border-slate-100 flex items-center justify-between">
              <h2 className="text-base font-bold">
                {modal === 'create' ? '新建用户' : `编辑用户:${form.username}`}
              </h2>
              <button onClick={closeModal} disabled={submitting}
                      className="text-slate-400 hover:text-slate-600 disabled:opacity-30">
                <i className="fa-solid fa-xmark text-lg" />
              </button>
            </div>
            <form onSubmit={submit} className="px-6 py-5 space-y-4">
              <div>
                <label className="block text-sm font-medium text-slate-700 mb-1">
                  用户名 <span className="text-red-500">*</span>
                </label>
                <input type="text" maxLength={64} required
                       disabled={modal !== 'create'}
                       value={form.username}
                       onChange={e => update('username', e.target.value)}
                       placeholder="例如:alice"
                       className="w-full px-3 py-2 text-sm font-mono border border-slate-200 rounded-lg focus:outline-none focus:ring-2 focus:ring-brand-200 disabled:bg-slate-50" />
              </div>
              <div>
                <label className="block text-sm font-medium text-slate-700 mb-1">邮箱</label>
                <input type="email" maxLength={128}
                       value={form.email}
                       onChange={e => update('email', e.target.value)}
                       placeholder="alice@example.com"
                       className="w-full px-3 py-2 text-sm border border-slate-200 rounded-lg focus:outline-none focus:ring-2 focus:ring-brand-200" />
              </div>
              <div className="grid grid-cols-2 gap-3">
                <div>
                  <label className="block text-sm font-medium text-slate-700 mb-1">
                    角色 <span className="text-xs text-slate-400">(逗号分隔)</span>
                  </label>
                  <input type="text" value={form.rolesText}
                         onChange={e => update('rolesText', e.target.value)}
                         placeholder="member, admin"
                         className="w-full px-3 py-2 text-sm font-mono border border-slate-200 rounded-lg focus:outline-none focus:ring-2 focus:ring-brand-200" />
                  <div className="text-xs text-slate-400 mt-1">可选:member / admin / owner</div>
                </div>
                <div>
                  <label className="block text-sm font-medium text-slate-700 mb-1">状态</label>
                  <select value={form.status} onChange={e => update('status', e.target.value)}
                          className="w-full px-3 py-2 text-sm border border-slate-200 rounded-lg focus:outline-none focus:ring-2 focus:ring-brand-200">
                    <option value="active">active</option>
                    <option value="inactive">inactive</option>
                    <option value="suspended">suspended</option>
                    <option value="invited">invited</option>
                  </select>
                </div>
              </div>

              {submitError && (
                <div className="bg-red-50 border border-red-200 text-red-700 rounded-lg px-3 py-2 text-sm">
                  {submitError}
                </div>
              )}

              <div className="flex items-center justify-end gap-3 pt-2 border-t border-slate-100 -mx-6 px-6 -mb-5 pb-4">
                <button type="button" onClick={closeModal} disabled={submitting}
                        className="px-4 py-2 text-sm border border-slate-200 rounded-lg hover:bg-slate-50 disabled:opacity-50">
                  取消
                </button>
                <button type="submit" disabled={submitting}
                        className="inline-flex items-center gap-2 px-4 py-2 bg-brand-500 hover:bg-brand-600 disabled:bg-slate-300 text-white rounded-lg text-sm font-medium">
                  {submitting
                    ? <><i className="fa-solid fa-spinner fa-spin" /> 保存中…</>
                    : (modal === 'create' ? '创建' : '保存')}
                </button>
              </div>
            </form>
          </div>
        </div>
      )}
    </div>
  )
}