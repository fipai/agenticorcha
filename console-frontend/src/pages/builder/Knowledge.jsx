import { useState } from 'react'
import { api } from '../../services/api'
import { useApi } from '../../hooks/useApi'
import { Loading } from '../../components/common/Loading'
import { ErrorState } from '../../components/common/ErrorState'
import { DemoDataChip } from '../../components/common/DemoDataChip'

const TITLE = '📚 知识库'
const DESC = '管理知识库 — RAGFlow/ZSK 索引配置与检索参数'

const EMPTY_FORM = {
  name: '',
  description: '',
  datasetIdsText: '',
}

export default function Knowledge() {
  const { data, loading, error, reload } = useApi('/api/v1/knowledge?page=1&pageSize=50', [])
  const [keyword, setKeyword] = useState('')

  const [modal, setModal] = useState(null)
  const [form, setForm] = useState(EMPTY_FORM)
  const [submitting, setSubmitting] = useState(false)
  const [submitError, setSubmitError] = useState('')

  function load() { reload() }

  const filtered = keyword
    ? (data.items || []).filter(k =>
        (k.name || '').includes(keyword) ||
        (k.description || '').includes(keyword))
    : (data.items || [])

  function openCreate() {
    setForm(EMPTY_FORM)
    setSubmitError('')
    setModal('create')
  }

  function openEdit(row) {
    setForm({
      name: row.name || '',
      description: row.description || '',
      datasetIdsText: (row.datasetIds || []).join(', '),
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
    if (!form.name.trim()) { setSubmitError('知识库名称必填'); return }
    const isEdit = modal !== 'create'
    const id = isEdit ? (modal.id || modal.knowledgeId) : null
    setSubmitting(true)
    setSubmitError('')
    try {
      const ids = form.datasetIdsText.split(/[,\s]+/).filter(Boolean)
      const body = {
        name: form.name.trim(),
        description: form.description.trim(),
        datasetIds: ids,
      }
      if (isEdit) {
        await api.put(`/api/v1/knowledge/${encodeURIComponent(id)}`, body)
      } else {
        await api.post('/api/v1/knowledge', body)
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
    const id = row.id || row.knowledgeId
    if (!window.confirm(`确认删除知识库「${row.name}」?`)) return
    try {
      await api.del(`/api/v1/knowledge/${encodeURIComponent(id)}`)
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
          <i className="fa-solid fa-plus" /> 新建知识库
        </button>
      </div>

      <div className="bg-white rounded-xl border border-slate-200 overflow-hidden">
        <div className="px-5 py-3 border-b border-slate-100 flex items-center gap-3">
          <div className="flex-1 max-w-sm relative">
            <i className="fa-solid fa-search absolute left-3 top-1/2 -translate-y-1/2 text-slate-400 text-sm" />
            <input
              type="text"
              placeholder="搜索 name / 描述"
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
                <th className="text-left px-5 py-2 font-medium">描述</th>
                <th className="text-left px-5 py-2 font-medium">dataset_ids</th>
                <th className="text-left px-5 py-2 font-medium">index_config</th>
                <th className="text-left px-5 py-2 font-medium">retrieval</th>
                <th className="text-left px-5 py-2 font-medium">updated_at</th>
                <th className="text-right px-5 py-2 font-medium">操作</th>
              </tr>
            </thead>
            <tbody className="divide-y divide-slate-100">
              {filtered.map(k => {
                const id = k.id || k.knowledgeId
                const ic = k.indexConfig
                const rt = k.retrieval
                return (
                  <tr key={id} className="hover:bg-slate-50">
                    <td className="px-5 py-3 text-slate-800">
                      <span className="inline-flex items-center gap-1.5">
                        {k.name || '—'}
                        {k.dataSource === 'DEMO' && <DemoDataChip />}
                      </span>
                    </td>
                    <td className="px-5 py-3 text-slate-500 text-xs max-w-xs truncate" title={k.description}>
                      {k.description || '—'}
                    </td>
                    <td className="px-5 py-3 text-slate-500 text-xs font-mono">
                      {Array.isArray(k.datasetIds) && k.datasetIds.length > 0
                        ? k.datasetIds.join(', ')
                        : <span className="text-slate-300">—</span>}
                    </td>
                    <td className="px-5 py-3 text-slate-500 text-xs font-mono">
                      {ic
                        ? <>{ic.type || '—'}{ic.chunkSize ? ` · ${ic.chunkSize}` : ''}</>
                        : <span className="text-slate-300">—</span>}
                    </td>
                    <td className="px-5 py-3 text-slate-500 text-xs font-mono">
                      {rt
                        ? <>{rt.strategy || '—'}{rt.topK ? ` · topK=${rt.topK}` : ''}{rt.minScore ? ` ≥${rt.minScore}` : ''}</>
                        : <span className="text-slate-300">—</span>}
                    </td>
                    <td className="px-5 py-3 text-slate-500 text-xs">
                      {k.updatedAt ? new Date(k.updatedAt).toLocaleString() : '—'}
                    </td>
                    <td className="px-5 py-3 text-right">
                      <button onClick={() => openEdit(k)}
                              className="px-2 py-1 text-xs text-brand-600 hover:bg-brand-50 rounded">
                        编辑
                      </button>
                      <button onClick={() => remove(k)}
                              className="ml-1 px-2 py-1 text-xs text-red-600 hover:bg-red-50 rounded">
                        删除
                      </button>
                    </td>
                  </tr>
                )
              })}
              {filtered.length === 0 && (
                <tr><td colSpan="7" className="px-5 py-10 text-center text-slate-400">暂无知识库</td></tr>
              )}
            </tbody>
          </table>
        )}
      </div>

      <div className="text-xs text-slate-400 px-1">
        数据源:gateway Resource 表 (type='kb')。
        index_config / retrieval / updated_at 上游没给就显示「—」,不填默认策略。
      </div>

      {modal !== null && (
        <div className="fixed inset-0 z-50 flex items-center justify-center bg-slate-900/40 backdrop-blur-sm"
             onClick={closeModal}>
          <div className="bg-white rounded-xl shadow-2xl w-full max-w-lg mx-4 overflow-hidden"
               onClick={e => e.stopPropagation()}>
            <div className="px-6 py-4 border-b border-slate-100 flex items-center justify-between">
              <h2 className="text-base font-bold">
                {modal === 'create' ? '新建知识库' : `编辑知识库:${form.name}`}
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
                       placeholder="例如:产品手册 v2.1"
                       className="w-full px-3 py-2 text-sm border border-slate-200 rounded-lg focus:outline-none focus:ring-2 focus:ring-brand-200 disabled:bg-slate-50" />
              </div>
              <div>
                <label className="block text-sm font-medium text-slate-700 mb-1">描述</label>
                <textarea maxLength={500} rows={3}
                          value={form.description}
                          onChange={e => update('description', e.target.value)}
                          placeholder="知识库内容简介"
                          className="w-full px-3 py-2 text-sm border border-slate-200 rounded-lg focus:outline-none focus:ring-2 focus:ring-brand-200" />
              </div>
              <div>
                <label className="block text-sm font-medium text-slate-700 mb-1">
                  关联 dataset_ids <span className="text-xs text-slate-400">(逗号分隔)</span>
                </label>
                <input type="text"
                       value={form.datasetIdsText}
                       onChange={e => update('datasetIdsText', e.target.value)}
                       placeholder="例如:1, 4"
                       className="w-full px-3 py-2 text-sm font-mono border border-slate-200 rounded-lg focus:outline-none focus:ring-2 focus:ring-brand-200" />
                <div className="text-xs text-slate-400 mt-1">关联的数据集 ID,接 join 表后落地,目前仅作为提示字段。</div>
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