import { useState } from 'react'
import { api } from '../../services/api'
import { useApi } from '../../hooks/useApi'
import { Loading } from '../../components/common/Loading'
import { ErrorState } from '../../components/common/ErrorState'
import { DemoDataChip } from '../../components/common/DemoDataChip'

const TITLE = '🧰 技能管理'
const DESC = '管理所有可被智能体调用的技能 — 直连 gateway /api/v1/skills'

const EMPTY_FORM = {
  name: '',
  nameCn: '',
  description: '',
  type: '',
  category: '',
  author: 'system',
  version: '1.0.0',
}

function normalizeAgentIds(skill) {
  // Phase P1-A — accept both gateway agent_ids[] (new wire) and legacy
  // single agent_id string. Return [] when neither is present.
  if (Array.isArray(skill.agentIds) && skill.agentIds.length > 0) {
    return skill.agentIds.map(String).filter(s => s && s.trim())
  }
  if (Array.isArray(skill.agent_ids) && skill.agent_ids.length > 0) {
    return skill.agent_ids.map(String).filter(s => s && s.trim())
  }
  if (skill.agentId) return [String(skill.agentId)]
  if (skill.agent_id) return [String(skill.agent_id)]
  return []
}

function SharedBindingCell({ skill }) {
  // Phase P1-A — show a shared badge when the skill is bound to >1 agent.
  // Click the badge to lazily fetch /api/v1/skills/{id}/bindings and expand
  // the list of agent names inline.
  const ids = normalizeAgentIds(skill)
  const id = skill.skillId || skill.id
  const [open, setOpen] = useState(false)
  const [agents, setAgents] = useState(null)
  const [err, setErr] = useState('')

  async function toggle() {
    if (open) { setOpen(false); return }
    setOpen(true)
    if (agents !== null) return
    try {
      const rows = await api.get(`/api/v1/skills/${encodeURIComponent(id)}/bindings`)
      setAgents(Array.isArray(rows) ? rows : [])
    } catch (e) {
      setErr(String(e.message || e))
    }
  }

  if (ids.length === 0) {
    return <span className="text-slate-400 text-xs">未绑定</span>
  }
  if (ids.length === 1) {
    return <span className="text-slate-700 text-xs">1 个智能体</span>
  }
  return (
    <div className="flex flex-col items-end gap-1">
      <button type="button" onClick={toggle}
              className="inline-flex items-center gap-1 px-2 py-0.5 text-xs rounded-full bg-violet-50 text-violet-700 border border-violet-200 hover:bg-violet-100">
        <i className="fa-solid fa-share-nodes" /> 共享 · {ids.length} 个智能体
        <i className={`fa-solid ${open ? 'fa-chevron-up' : 'fa-chevron-down'} text-[10px]`} />
      </button>
      {open && (
        <div className="bg-slate-50 border border-slate-200 rounded-lg px-3 py-2 text-xs text-slate-700 max-w-xs">
          {err ? <span className="text-red-600">{err}</span>
            : agents === null ? <span className="text-slate-400">加载中…</span>
            : agents.length === 0 ? <span className="text-slate-400">无</span>
            : (
              <ul className="space-y-0.5">
                {agents.map(a => (
                  <li key={a.agentId || a.agent_id || a.id} className="flex items-center gap-1">
                    <i className="fa-solid fa-robot text-slate-400 text-[10px]" />
                    <span>{a.name || a.displayName || a.agentId || a.id}</span>
                  </li>
                ))}
              </ul>
            )}
        </div>
      )}
    </div>
  )
}

export default function Skills() {
  const { data, loading, error, reload, setData } = useApi('/api/v1/skills?page=1&pageSize=50', [])
  const [keyword, setKeyword] = useState('')

  const [modal, setModal] = useState(null)
  const [form, setForm] = useState(EMPTY_FORM)
  const [submitting, setSubmitting] = useState(false)
  const [submitError, setSubmitError] = useState('')

  function load() { reload() }

  const filtered = keyword
    ? (data.items || []).filter(s =>
        (s.name || '').includes(keyword) ||
        (s.displayName || '').includes(keyword) ||
        (s.description || '').includes(keyword))
    : (data.items || [])

  function openCreate() {
    setForm(EMPTY_FORM)
    setSubmitError('')
    setModal('create')
  }

  function openEdit(row) {
    setForm({
      name: row.name || '',
      nameCn: row.displayName || '',
      description: row.description || '',
      type: row.type || '',
      category: row.type || '',
      author: row.author || 'system',
      version: row.version || '1.0.0',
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
    if (!form.name.trim()) { setSubmitError('技能名(name)必填'); return }
    const isEdit = modal !== 'create'
    const id = isEdit ? (modal.skillId || modal.id) : null
    setSubmitting(true)
    setSubmitError('')
    try {
      const body = {
        name: form.name.trim(),
        nameCn: form.nameCn.trim() || form.name.trim(),
        description: form.description.trim(),
        type: form.type.trim(),
        category: form.category.trim() || form.type.trim(),
        author: form.author.trim() || 'system',
        version: form.version.trim() || '1.0.0',
      }
      if (isEdit) {
        await api.put(`/api/v1/skills/${encodeURIComponent(id)}`, body)
      } else {
        await api.post('/api/v1/skills', body)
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
    const id = row.skillId || row.id
    if (!window.confirm(`确认删除技能「${row.displayName || row.name || id}」?`)) return
    try {
      await api.del(`/api/v1/skills/${encodeURIComponent(id)}`)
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
          <i className="fa-solid fa-plus" /> 新建技能
        </button>
      </div>

      <div className="bg-white rounded-xl border border-slate-200 overflow-hidden">
        <div className="px-5 py-3 border-b border-slate-100 flex items-center gap-3">
          <div className="flex-1 max-w-sm relative">
            <i className="fa-solid fa-search absolute left-3 top-1/2 -translate-y-1/2 text-slate-400 text-sm" />
            <input
              type="text"
              placeholder="搜索 name / 展示名 / 描述"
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
          <div className="px-5 py-4"><ErrorState error={`加载失败:${error}`} onRetry={reload} /></div>
        ) : loading ? (
          <Loading className="px-5 py-12" />
        ) : (
          <table className="w-full text-sm">
            <thead className="bg-slate-50 text-slate-500 text-xs uppercase">
              <tr>
                <th className="text-left px-5 py-2 font-medium">name</th>
                <th className="text-left px-5 py-2 font-medium">展示名</th>
                <th className="text-left px-5 py-2 font-medium">类型</th>
                <th className="text-left px-5 py-2 font-medium">版本</th>
                <th className="text-left px-5 py-2 font-medium">作者</th>
                <th className="text-right px-5 py-2 font-medium">绑定数</th>
                <th className="text-left px-5 py-2 font-medium">智能体</th>
                <th className="text-left px-5 py-2 font-medium">描述</th>
                <th className="text-right px-5 py-2 font-medium">操作</th>
              </tr>
            </thead>
            <tbody className="divide-y divide-slate-100">
              {filtered.map(s => {
                const id = s.skillId || s.id
                return (
                  <tr key={id} className="hover:bg-slate-50">
                    <td className="px-5 py-3 font-mono text-xs text-slate-800">
                      <span className="inline-flex items-center gap-1.5">
                        {s.name || '—'}
                        {s.dataSource === 'DEMO' && <DemoDataChip />}
                      </span>
                    </td>
                    <td className="px-5 py-3 text-slate-700">{s.displayName || '—'}</td>
                    <td className="px-5 py-3 text-slate-500 text-xs">{s.type || '—'}</td>
                    <td className="px-5 py-3 text-slate-500 text-xs font-mono">{s.version || '—'}</td>
                    <td className="px-5 py-3 text-slate-500 text-xs">{s.author || '—'}</td>
                    <td className="px-5 py-3 text-right text-slate-700">{s.bindingCount ?? 0}</td>
                    <td className="px-5 py-3 text-right">
                      <SharedBindingCell skill={s} />
                    </td>
                    <td className="px-5 py-3 text-slate-500 text-xs max-w-xs truncate" title={s.description}>
                      {s.description || '—'}
                    </td>
                    <td className="px-5 py-3 text-right">
                      <button onClick={() => openEdit(s)}
                              className="px-2 py-1 text-xs text-brand-600 hover:bg-brand-50 rounded">
                        编辑
                      </button>
                      <button onClick={() => remove(s)}
                              className="ml-1 px-2 py-1 text-xs text-red-600 hover:bg-red-50 rounded">
                        删除
                      </button>
                    </td>
                  </tr>
                )
              })}
              {filtered.length === 0 && (
                <tr><td colSpan="9" className="px-5 py-10 text-center text-slate-400">暂无技能</td></tr>
              )}
            </tbody>
          </table>
        )}
      </div>

      <div className="text-xs text-slate-400 px-1">
        数据源:gateway 共享 SQLite <code>data/dev.db.skills</code>。
        新建/编辑/删除会立即同步到 unified <code>/api/v1/skills</code>。
        「智能体」列展示该 skill 的所有 binding agent;
        <span className="text-violet-700">紫色徽章</span>表示被多个智能体共享(Phase P1-A)。
      </div>

      {modal !== null && (
        <div className="fixed inset-0 z-50 flex items-center justify-center bg-slate-900/40 backdrop-blur-sm"
             onClick={closeModal}>
          <div className="bg-white rounded-xl shadow-2xl w-full max-w-lg mx-4 overflow-hidden"
               onClick={e => e.stopPropagation()}>
            <div className="px-6 py-4 border-b border-slate-100 flex items-center justify-between">
              <h2 className="text-base font-bold">
                {modal === 'create' ? '新建技能' : `编辑技能:${form.name}`}
              </h2>
              <button onClick={closeModal} disabled={submitting}
                      className="text-slate-400 hover:text-slate-600 disabled:opacity-30">
                <i className="fa-solid fa-xmark text-lg" />
              </button>
            </div>
            <form onSubmit={submit} className="px-6 py-5 space-y-4">
              <div>
                <label className="block text-sm font-medium text-slate-700 mb-1">
                  技能名 (name) <span className="text-red-500">*</span>
                </label>
                <input type="text" maxLength={64} required
                       disabled={modal !== 'create'}
                       value={form.name}
                       onChange={e => update('name', e.target.value)}
                       placeholder="例如:fast-search"
                       className="w-full px-3 py-2 text-sm font-mono border border-slate-200 rounded-lg focus:outline-none focus:ring-2 focus:ring-brand-200 disabled:bg-slate-50 disabled:text-slate-500" />
                <div className="text-xs text-slate-400 mt-1">英文标识,创建后不可修改。</div>
              </div>
              <div>
                <label className="block text-sm font-medium text-slate-700 mb-1">展示名</label>
                <input type="text" maxLength={128}
                       value={form.nameCn}
                       onChange={e => update('nameCn', e.target.value)}
                       placeholder="中文展示名,默认等于 name"
                       className="w-full px-3 py-2 text-sm border border-slate-200 rounded-lg focus:outline-none focus:ring-2 focus:ring-brand-200" />
              </div>
              <div className="grid grid-cols-2 gap-3">
                <div>
                  <label className="block text-sm font-medium text-slate-700 mb-1">类型</label>
                  <input type="text" maxLength={64}
                         value={form.type}
                         onChange={e => update('type', e.target.value)}
                         placeholder="例如:数据查询"
                         className="w-full px-3 py-2 text-sm border border-slate-200 rounded-lg focus:outline-none focus:ring-2 focus:ring-brand-200" />
                </div>
                <div>
                  <label className="block text-sm font-medium text-slate-700 mb-1">分类</label>
                  <input type="text" maxLength={64}
                         value={form.category}
                         onChange={e => update('category', e.target.value)}
                         placeholder="默认等于 type"
                         className="w-full px-3 py-2 text-sm border border-slate-200 rounded-lg focus:outline-none focus:ring-2 focus:ring-brand-200" />
                </div>
              </div>
              <div className="grid grid-cols-2 gap-3">
                <div>
                  <label className="block text-sm font-medium text-slate-700 mb-1">版本</label>
                  <input type="text" maxLength={32}
                         value={form.version}
                         onChange={e => update('version', e.target.value)}
                         placeholder="1.0.0"
                         className="w-full px-3 py-2 text-sm font-mono border border-slate-200 rounded-lg focus:outline-none focus:ring-2 focus:ring-brand-200" />
                </div>
                <div>
                  <label className="block text-sm font-medium text-slate-700 mb-1">作者</label>
                  <input type="text" maxLength={64}
                         value={form.author}
                         onChange={e => update('author', e.target.value)}
                         placeholder="system"
                         className="w-full px-3 py-2 text-sm border border-slate-200 rounded-lg focus:outline-none focus:ring-2 focus:ring-brand-200" />
                </div>
              </div>
              <div>
                <label className="block text-sm font-medium text-slate-700 mb-1">描述</label>
                <textarea maxLength={500} rows={3}
                          value={form.description}
                          onChange={e => update('description', e.target.value)}
                          placeholder="技能的能力描述,前端市场页展示用"
                          className="w-full px-3 py-2 text-sm border border-slate-200 rounded-lg focus:outline-none focus:ring-2 focus:ring-brand-200" />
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