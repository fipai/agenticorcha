import { useState } from 'react'
import { api } from '../../services/api'
import { useApi } from '../../hooks/useApi'
import { Loading } from '../../components/common/Loading'
import { ErrorState } from '../../components/common/ErrorState'
import { DemoDataChip } from '../../components/common/DemoDataChip'

const TITLE = '📊 数据集'
const DESC = '管理结构化数据集 — 直连 gateway /api/v1/datasets'

const EMPTY_FORM = {
  name: '',
  format: 'jsonl',
  version: '',
}

function StatusBadge({ status }) {
  const map = {
    ready:     'bg-emerald-50 text-emerald-700 border-emerald-100',
    building:  'bg-sky-50 text-sky-700 border-sky-100',
    failed:    'bg-red-50 text-red-700 border-red-100',
    archived:  'bg-slate-50 text-slate-500 border-slate-200',
  }
  // 没有 status 就是「上游没给」—— 不拿 unknown 当成一个状态显示
  if (!status) {
    return <span className="inline-block px-2 py-0.5 text-xs rounded border bg-slate-50 text-slate-400 border-slate-200">—</span>
  }
  const cls = map[status] || map.archived
  return <span className={`inline-block px-2 py-0.5 text-xs rounded border ${cls}`}>{status}</span>
}

function fmtSize(bytes) {
  if (!bytes) return '—'
  if (bytes < 1024) return `${bytes} B`
  if (bytes < 1024 * 1024) return `${(bytes / 1024).toFixed(1)} KB`
  if (bytes < 1024 * 1024 * 1024) return `${(bytes / 1024 / 1024).toFixed(1)} MB`
  return `${(bytes / 1024 / 1024 / 1024).toFixed(2)} GB`
}

export default function Datasets() {
  const { data, loading, error, reload } = useApi('/api/v1/datasets?page=1&pageSize=50', [])
  const [keyword, setKeyword] = useState('')

  const [modal, setModal] = useState(null)
  const [form, setForm] = useState(EMPTY_FORM)
  const [submitting, setSubmitting] = useState(false)
  const [submitError, setSubmitError] = useState('')

  function load() { reload() }

  const filtered = keyword
    ? (data.items || []).filter(d =>
        (d.name || '').includes(keyword) ||
        (d.format || '').includes(keyword))
    : (data.items || [])

  function openCreate() {
    setForm(EMPTY_FORM)
    setSubmitError('')
    setModal('create')
  }

  function openEdit(row) {
    setForm({
      name: row.name || '',
      format: row.format || 'jsonl',
      version: row.version || '',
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
    if (!form.name.trim()) { setSubmitError('数据集名称必填'); return }
    const isEdit = modal !== 'create'
    const id = isEdit ? (modal.id || modal.datasetId) : null
    setSubmitting(true)
    setSubmitError('')
    try {
      const body = {
        name: form.name.trim(),
        format: form.format.trim(),
        version: form.version.trim(),
      }
      if (isEdit) {
        await api.put(`/api/v1/datasets/${encodeURIComponent(id)}`, body)
      } else {
        await api.post('/api/v1/datasets', body)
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
    const id = row.id || row.datasetId
    if (!window.confirm(`确认删除数据集「${row.name}」?`)) return
    try {
      await api.del(`/api/v1/datasets/${encodeURIComponent(id)}`)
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
          <i className="fa-solid fa-plus" /> 新建数据集
        </button>
      </div>

      <div className="bg-white rounded-xl border border-slate-200 overflow-hidden">
        <div className="px-5 py-3 border-b border-slate-100 flex items-center gap-3">
          <div className="flex-1 max-w-sm relative">
            <i className="fa-solid fa-search absolute left-3 top-1/2 -translate-y-1/2 text-slate-400 text-sm" />
            <input
              type="text"
              placeholder="搜索 name / format"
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
                <th className="text-left px-5 py-2 font-medium">format</th>
                <th className="text-left px-5 py-2 font-medium">version</th>
                <th className="text-right px-5 py-2 font-medium">size</th>
                <th className="text-left px-5 py-2 font-medium">status</th>
                <th className="text-left px-5 py-2 font-medium">updated_at</th>
                <th className="text-right px-5 py-2 font-medium">操作</th>
              </tr>
            </thead>
            <tbody className="divide-y divide-slate-100">
              {filtered.map(d => {
                const id = d.id || d.datasetId
                return (
                  <tr key={id} className="hover:bg-slate-50">
                    <td className="px-5 py-3 text-slate-800">
                      <span className="inline-flex items-center gap-1.5">
                        {d.name || '—'}
                        {d.dataSource === 'DEMO' && <DemoDataChip />}
                      </span>
                    </td>
                    <td className="px-5 py-3 text-slate-500 text-xs font-mono">{d.format || '—'}</td>
                    <td className="px-5 py-3 text-slate-500 text-xs font-mono">{d.version || '—'}</td>
                    <td className="px-5 py-3 text-right text-slate-700">{fmtSize(d.sizeBytes)}</td>
                    <td className="px-5 py-3"><StatusBadge status={d.status} /></td>
                    <td className="px-5 py-3 text-slate-500 text-xs">
                      {d.updatedAt ? new Date(d.updatedAt).toLocaleString() : '—'}
                    </td>
                    <td className="px-5 py-3 text-right">
                      <button onClick={() => openEdit(d)}
                              className="px-2 py-1 text-xs text-brand-600 hover:bg-brand-50 rounded">
                        编辑
                      </button>
                      <button onClick={() => remove(d)}
                              className="ml-1 px-2 py-1 text-xs text-red-600 hover:bg-red-50 rounded">
                        删除
                      </button>
                    </td>
                  </tr>
                )
              })}
              {filtered.length === 0 && (
                <tr><td colSpan="7" className="px-5 py-10 text-center text-slate-400">暂无数据集</td></tr>
              )}
            </tbody>
          </table>
        )}
      </div>

      <div className="text-xs text-slate-400 px-1">
        数据源:gateway Resource 表 (type='ds')。size / status / updated_at 在上游没有对应字段,
        显示「—」而不是补默认值。
      </div>

      {modal !== null && (
        <div className="fixed inset-0 z-50 flex items-center justify-center bg-slate-900/40 backdrop-blur-sm"
             onClick={closeModal}>
          <div className="bg-white rounded-xl shadow-2xl w-full max-w-lg mx-4 overflow-hidden"
               onClick={e => e.stopPropagation()}>
            <div className="px-6 py-4 border-b border-slate-100 flex items-center justify-between">
              <h2 className="text-base font-bold">
                {modal === 'create' ? '新建数据集' : `编辑数据集:${form.name}`}
              </h2>
              <button onClick={closeModal} disabled={submitting}
                      className="text-slate-400 hover:text-slate-600 disabled:opacity-30">
                <i className="fa-solid fa-xmark text-lg" />
              </button>
            </div>
            <form onSubmit={submit} className="px-6 py-5 space-y-4">
              <div>
                <label className="block text-sm font-medium text-slate-700 mb-1">
                  名称 <span className="text-red-500">*</span>
                </label>
                <input type="text" maxLength={255} required
                       disabled={modal !== 'create'}
                       value={form.name}
                       onChange={e => update('name', e.target.value)}
                       placeholder="例如:2026 年销售明细"
                       className="w-full px-3 py-2 text-sm border border-slate-200 rounded-lg focus:outline-none focus:ring-2 focus:ring-brand-200 disabled:bg-slate-50" />
              </div>
              <div className="grid grid-cols-2 gap-3">
                <div>
                  <label className="block text-sm font-medium text-slate-700 mb-1">格式</label>
                  <select value={form.format}
                          onChange={e => update('format', e.target.value)}
                          className="w-full px-3 py-2 text-sm border border-slate-200 rounded-lg focus:outline-none focus:ring-2 focus:ring-brand-200">
                    <option value="jsonl">jsonl</option>
                    <option value="csv">csv</option>
                    <option value="parquet">parquet</option>
                    <option value="excel">excel</option>
                  </select>
                </div>
                <div>
                  <label className="block text-sm font-medium text-slate-700 mb-1">版本</label>
                  <input type="text" maxLength={64}
                         value={form.version}
                         onChange={e => update('version', e.target.value)}
                         placeholder="例如:v2026.09"
                         className="w-full px-3 py-2 text-sm font-mono border border-slate-200 rounded-lg focus:outline-none focus:ring-2 focus:ring-brand-200" />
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