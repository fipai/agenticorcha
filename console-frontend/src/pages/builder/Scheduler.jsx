import { useState } from 'react'
import { api } from '../../services/api'
import { useApi } from '../../hooks/useApi'
import { Loading } from '../../components/common/Loading'
import { ErrorState } from '../../components/common/ErrorState'
import DemoDataChip from '../../components/common/DemoDataChip'

const TITLE = '⏰ 调度器'
const DESC = '计划 / 周期任务 — 来自 gateway tasks 表,支持按状态 / 类型过滤'

const STATUS_MAP = {
  pending:    'bg-slate-50 text-slate-500 border-slate-200',
  running:    'bg-sky-50 text-sky-700 border-sky-100',
  scheduled:  'bg-amber-50 text-amber-700 border-amber-100',
  completed:  'bg-emerald-50 text-emerald-700 border-emerald-100',
  failed:     'bg-red-50 text-red-700 border-red-100',
  cancelled:  'bg-slate-50 text-slate-400 border-slate-200',
}

/** 演示数据里 type/status 是中文，真实数据是英文 —— 两边都得能显示、都能筛。 */
const TYPE_OPTIONS = ['cron', 'once', 'interval', 'auto', 'manual']
const STATUS_OPTIONS = ['scheduled', 'running', 'completed', 'failed', 'cancelled']

function StatusBadge({ status }) {
  const cls = STATUS_MAP[status] || STATUS_MAP.pending
  return <span className={`inline-block px-2 py-0.5 text-xs rounded border ${cls}`}>{status || 'unknown'}</span>
}

const EMPTY_FORM = {
  type: 'cron',
  name: '',
  description: '',
  schedule: '',
  status: 'scheduled',
}

export default function Scheduler() {
  const { data, loading, error, reload } = useApi('/api/v1/scheduler/tasks?page=1&pageSize=100', [])
  const [keyword, setKeyword] = useState('')
  const [statusFilter, setStatusFilter] = useState('')
  const [modal, setModal] = useState(null)
  const [form, setForm] = useState(EMPTY_FORM)
  const [submitting, setSubmitting] = useState(false)
  const [submitError, setSubmitError] = useState('')

  function load() { reload() }

  const rows = data.items || []

  /** 下拉选项 = 固定候选 + 数据里实际出现过的值（演示数据是中文，不能只列英文）。 */
  const typeOptions = [...new Set([...TYPE_OPTIONS, ...rows.map(t => t.type).filter(Boolean)])]
  const statusOptions = [...new Set([...STATUS_OPTIONS, ...rows.map(t => t.status).filter(Boolean)])]

  const filtered = rows.filter(t => {
    if (statusFilter && t.status !== statusFilter) return false
    if (keyword) {
      const k = keyword.toLowerCase()
      return (t.name || '').toLowerCase().includes(k) ||
             (t.description || '').toLowerCase().includes(k) ||
             (t.type || '').toLowerCase().includes(k)
    }
    return true
  })

  function openCreate() {
    setForm(EMPTY_FORM)
    setSubmitError('')
    setModal('create')
  }

  function openEdit(row) {
    setForm({
      type: row.type || 'cron',
      name: row.name || '',
      description: row.description || '',
      schedule: row.schedule || row.time || '',
      status: row.status || 'scheduled',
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
    if (!form.name.trim()) { setSubmitError('任务名必填'); return }
    const isEdit = modal !== 'create'
    const id = isEdit ? modal.id : null
    setSubmitting(true)
    setSubmitError('')
    try {
      const body = {
        type: form.type.trim() || 'cron',
        name: form.name.trim(),
        description: form.description.trim(),
        schedule: form.schedule.trim(),
        status: form.status.trim() || 'scheduled',
      }
      if (isEdit) {
        await api.put(`/api/v1/scheduler/tasks/${encodeURIComponent(id)}`, body)
      } else {
        await api.post('/api/v1/scheduler/tasks', body)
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
    if (!window.confirm(`确认删除任务「${row.name}」?`)) return
    try {
      await api.del(`/api/v1/scheduler/tasks/${encodeURIComponent(row.id)}`)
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
          <i className="fa-solid fa-plus" /> 新建任务
        </button>
      </div>

      <div className="bg-white rounded-xl border border-slate-200 overflow-hidden">
        <div className="px-5 py-3 border-b border-slate-100 flex items-center gap-3 flex-wrap">
          <div className="flex-1 max-w-sm relative">
            <i className="fa-solid fa-search absolute left-3 top-1/2 -translate-y-1/2 text-slate-400 text-sm" />
            <input type="text" placeholder="搜索 name / desc / type"
                   value={keyword}
                   onChange={e => setKeyword(e.target.value)}
                   className="w-full pl-9 pr-3 py-2 text-sm border border-slate-200 rounded-lg focus:outline-none focus:ring-2 focus:ring-brand-200" />
          </div>
          <select value={statusFilter} onChange={e => setStatusFilter(e.target.value)}
                  className="px-2 py-1 text-sm border border-slate-200 rounded-lg">
            <option value="">全部状态</option>
            {statusOptions.map(s => <option key={s} value={s}>{s}</option>)}
          </select>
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
                <th className="text-left px-5 py-2 font-medium">type</th>
                <th className="text-left px-5 py-2 font-medium">schedule</th>
                <th className="text-left px-5 py-2 font-medium">status</th>
                <th className="text-left px-5 py-2 font-medium">description</th>
                <th className="text-right px-5 py-2 font-medium">操作</th>
              </tr>
            </thead>
            <tbody className="divide-y divide-slate-100">
              {filtered.map(t => (
                <tr key={t.id} className="hover:bg-slate-50">
                  <td className="px-5 py-3 font-mono text-xs text-slate-800">
                    <span className="inline-flex items-center gap-2">
                      {t.name || '—'}
                      {t.dataSource === 'DEMO' && <DemoDataChip />}
                    </span>
                  </td>
                  <td className="px-5 py-3 text-slate-700 text-xs">{t.type || '—'}</td>
                  <td className="px-5 py-3 text-slate-500 text-xs font-mono">{t.schedule || t.time || '—'}</td>
                  <td className="px-5 py-3"><StatusBadge status={t.status} /></td>
                  <td className="px-5 py-3 text-slate-500 text-xs max-w-xs truncate" title={t.description}>
                    {t.description || t.desc || '—'}
                  </td>
                  <td className="px-5 py-3 text-right">
                    <button onClick={() => openEdit(t)}
                            className="px-2 py-1 text-xs text-brand-600 hover:bg-brand-50 rounded">编辑</button>
                    <button onClick={() => remove(t)}
                            className="ml-1 px-2 py-1 text-xs text-red-600 hover:bg-red-50 rounded">删除</button>
                  </td>
                </tr>
              ))}
              {filtered.length === 0 && (
                <tr><td colSpan="6" className="px-5 py-10 text-center text-slate-400">暂无任务</td></tr>
              )}
            </tbody>
          </table>
        )}
      </div>

      <div className="text-xs text-slate-400 px-1">
        数据源:Gateway <code>tasks</code> 表(agent 定时任务)。带「演示数据」标记的是平台内置样例。
      </div>

      {modal !== null && (
        <div className="fixed inset-0 z-50 flex items-center justify-center bg-slate-900/40 backdrop-blur-sm"
             onClick={closeModal}>
          <div className="bg-white rounded-xl shadow-2xl w-full max-w-lg mx-4 overflow-hidden"
               onClick={e => e.stopPropagation()}>
            <div className="px-6 py-4 border-b border-slate-100 flex items-center justify-between">
              <h2 className="text-base font-bold">
                {modal === 'create' ? '新建任务' : `编辑任务:${form.name}`}
              </h2>
              <button onClick={closeModal} disabled={submitting}
                      className="text-slate-400 hover:text-slate-600 disabled:opacity-30">
                <i className="fa-solid fa-xmark text-lg" />
              </button>
            </div>
            <form onSubmit={submit} className="px-6 py-5 space-y-4">
              <div className="grid grid-cols-2 gap-3">
                <div>
                  <label className="block text-sm font-medium text-slate-700 mb-1">类型</label>
                  <select value={form.type} onChange={e => update('type', e.target.value)}
                          className="w-full px-3 py-2 text-sm border border-slate-200 rounded-lg">
                    {typeOptions.map(t => <option key={t} value={t}>{t}</option>)}
                  </select>
                </div>
                <div>
                  <label className="block text-sm font-medium text-slate-700 mb-1">状态</label>
                  <select value={form.status} onChange={e => update('status', e.target.value)}
                          className="w-full px-3 py-2 text-sm border border-slate-200 rounded-lg">
                    {statusOptions.map(s => <option key={s} value={s}>{s}</option>)}
                  </select>
                </div>
              </div>
              <div>
                <label className="block text-sm font-medium text-slate-700 mb-1">
                  任务名 <span className="text-red-500">*</span>
                </label>
                <input type="text" maxLength={128} required
                       value={form.name}
                       onChange={e => update('name', e.target.value)}
                       placeholder="例如:daily-cleanup"
                       className="w-full px-3 py-2 text-sm font-mono border border-slate-200 rounded-lg focus:outline-none focus:ring-2 focus:ring-brand-200" />
              </div>
              <div>
                <label className="block text-sm font-medium text-slate-700 mb-1">
                  调度表达式 <span className="text-xs text-slate-400">(cron / ISO / 间隔秒)</span>
                </label>
                <input type="text" value={form.schedule}
                       onChange={e => update('schedule', e.target.value)}
                       placeholder="例如:0 2 * * *"
                       className="w-full px-3 py-2 text-sm font-mono border border-slate-200 rounded-lg focus:outline-none focus:ring-2 focus:ring-brand-200" />
              </div>
              <div>
                <label className="block text-sm font-medium text-slate-700 mb-1">描述</label>
                <textarea rows={3} value={form.description}
                          onChange={e => update('description', e.target.value)}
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
