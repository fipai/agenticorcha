import { useEffect, useState } from 'react'
import { api } from '../../services/api'

const TITLE = '🤖 模型设置'
const DESC = '管理全局 LLM 配置 — 直连 gateway /api/v1/models'

const EMPTY_FORM = {
  modelId: '',
  displayName: '',
  baseUrl: '',
  modelName: '',
  apiKey: '',
  isDefault: false,
}

function maskKey(k) {
  if (!k) return <span className="text-slate-300">—</span>
  if (k.length <= 10) return '••••'
  return `${k.slice(0, 6)}…${k.slice(-4)}`
}

function DefaultBadge({ on }) {
  return on
    ? <span className="inline-block px-2 py-0.5 text-xs rounded border bg-emerald-50 text-emerald-700 border-emerald-100">默认</span>
    : <span className="inline-block px-2 py-0.5 text-xs rounded border bg-slate-50 text-slate-500 border-slate-200">备用</span>
}

export default function Models() {
  const [data, setData] = useState({ items: [], total: 0 })
  const [loading, setLoading] = useState(true)
  const [error, setError] = useState('')
  const [keyword, setKeyword] = useState('')

  // 模态:null=关闭, 'create'=新建, row=编辑该行
  const [modal, setModal] = useState(null)
  const [form, setForm] = useState(EMPTY_FORM)
  const [submitting, setSubmitting] = useState(false)
  const [submitError, setSubmitError] = useState('')
  // 隐藏/显示明文 API Key(默认隐藏,防窥屏)
  const [showKey, setShowKey] = useState(false)

  async function load() {
    setLoading(true)
    setError('')
    try {
      const r = await api.get('/api/v1/models?page=1&pageSize=50')
      setData(r || { items: [], total: 0 })
    } catch (e) {
      setError(String(e.message || e))
    } finally {
      setLoading(false)
    }
  }

  useEffect(() => { load() }, [])

  const filtered = keyword
    ? (data.items || []).filter(m =>
        (m.modelId || m.id || '').includes(keyword) ||
        (m.displayName || '').includes(keyword) ||
        (m.vendor || '').includes(keyword) ||
        (m.modelName || '').includes(keyword))
    : (data.items || [])

  function openCreate() {
    setForm(EMPTY_FORM)
    setSubmitError('')
    setShowKey(false)
    setModal('create')
  }

  function openEdit(row) {
    setForm({
      modelId: row.modelId || row.id || '',
      displayName: row.displayName || '',
      baseUrl: row.baseUrl || '',
      modelName: row.modelName || '',
      apiKey: row.apiKey || '',
      isDefault: !!(row.isDefault ?? row.enabled),
    })
    setSubmitError('')
    setShowKey(false)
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
    if (!form.modelId.trim()) { setSubmitError('模型标识(model_id)必填'); return }
    if (!form.baseUrl.trim()) { setSubmitError('Base URL 必填'); return }
    if (!form.modelName.trim()) { setSubmitError('模型名称必填'); return }
    const isEdit = modal !== 'create'
    if (!isEdit && !form.apiKey.trim()) { setSubmitError('新建模型必须填写 API Key'); return }

    setSubmitting(true)
    setSubmitError('')
    try {
      const body = {
        modelId: form.modelId.trim(),
        displayName: form.displayName.trim() || form.modelId.trim(),
        baseUrl: form.baseUrl.trim(),
        modelName: form.modelName.trim(),
        isDefault: !!form.isDefault,
      }
      // 编辑时:留空 = 保持现有 key(网关 PUT 已修:空字符串不会覆盖)
      if (form.apiKey.trim()) body.apiKey = form.apiKey.trim()
      if (isEdit) {
        await api.put(`/api/v1/models/${encodeURIComponent(form.modelId)}`, body)
      } else {
        await api.post('/api/v1/models', body)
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
    const id = row.modelId || row.id
    if (!window.confirm(`确认删除模型「${id}」?该配置将被从 gateway dev.db 中移除,direct_llm 无法继续调用。`)) return
    try {
      await api.del(`/api/v1/models/${encodeURIComponent(id)}`)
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
          <i className="fa-solid fa-plus" /> 新建模型
        </button>
      </div>

      <div className="bg-white rounded-xl border border-slate-200 overflow-hidden">
        <div className="px-5 py-3 border-b border-slate-100 flex items-center gap-3">
          <div className="flex-1 max-w-sm relative">
            <i className="fa-solid fa-search absolute left-3 top-1/2 -translate-y-1/2 text-slate-400 text-sm" />
            <input
              type="text"
              placeholder="搜索 model_id / 名称 / vendor / 模型"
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
                <th className="text-left px-5 py-2 font-medium">model_id</th>
                <th className="text-left px-5 py-2 font-medium">展示名</th>
                <th className="text-left px-5 py-2 font-medium">vendor</th>
                <th className="text-left px-5 py-2 font-medium">模型</th>
                <th className="text-left px-5 py-2 font-medium">API Key</th>
                <th className="text-left px-5 py-2 font-medium">默认</th>
                <th className="text-right px-5 py-2 font-medium">操作</th>
              </tr>
            </thead>
            <tbody className="divide-y divide-slate-100">
              {filtered.map(m => {
                const id = m.modelId || m.id
                return (
                  <tr key={id} className="hover:bg-slate-50">
                    <td className="px-5 py-3 font-mono text-xs text-slate-800">{id}</td>
                    <td className="px-5 py-3 text-slate-700">{m.displayName || '—'}</td>
                    <td className="px-5 py-3 text-slate-500 text-xs">{m.vendor || '—'}</td>
                    <td className="px-5 py-3 text-slate-600 text-xs">{m.modelName || '—'}</td>
                    <td className="px-5 py-3 font-mono text-xs">{maskKey(m.apiKey)}</td>
                    <td className="px-5 py-3"><DefaultBadge on={m.isDefault ?? m.enabled} /></td>
                    <td className="px-5 py-3 text-right">
                      <button onClick={() => openEdit(m)}
                              className="px-2 py-1 text-xs text-brand-600 hover:bg-brand-50 rounded">
                        编辑
                      </button>
                      <button onClick={() => remove(m)}
                              className="ml-1 px-2 py-1 text-xs text-red-600 hover:bg-red-50 rounded">
                        删除
                      </button>
                    </td>
                  </tr>
                )
              })}
              {filtered.length === 0 && (
                <tr><td colSpan="7" className="px-5 py-10 text-center text-slate-400">暂无模型</td></tr>
              )}
            </tbody>
          </table>
        )}
      </div>

      <div className="text-xs text-slate-400 px-1">
        数据源:gateway 共享 SQLite <code>data/dev.db.llm_configs</code>。新建/编辑后 direct_llm 进程会从缓存读到新配置(下次请求生效)。
      </div>

      {/* ── 模态 ── */}
      {modal !== null && (
        <div className="fixed inset-0 z-50 flex items-center justify-center bg-slate-900/40 backdrop-blur-sm"
             onClick={closeModal}>
          <div className="bg-white rounded-xl shadow-2xl w-full max-w-lg mx-4 overflow-hidden"
               onClick={e => e.stopPropagation()}>
            <div className="px-6 py-4 border-b border-slate-100 flex items-center justify-between">
              <h2 className="text-base font-bold">
                {modal === 'create' ? '新建模型' : `编辑模型:${form.modelId}`}
              </h2>
              <button onClick={closeModal} disabled={submitting}
                      className="text-slate-400 hover:text-slate-600 disabled:opacity-30">
                <i className="fa-solid fa-xmark text-lg" />
              </button>
            </div>
            <form onSubmit={submit} className="px-6 py-5 space-y-4">
              <div>
                <label className="block text-sm font-medium text-slate-700 mb-1">model_id <span className="text-red-500">*</span></label>
                <input
                  type="text" maxLength={64} required
                  disabled={modal !== 'create'}
                  value={form.modelId}
                  onChange={e => update('modelId', e.target.value)}
                  placeholder="例如:azure-gpt35 / qwen3-122b"
                  className="w-full px-3 py-2 text-sm font-mono border border-slate-200 rounded-lg focus:outline-none focus:ring-2 focus:ring-brand-200 disabled:bg-slate-50 disabled:text-slate-500"
                />
                <div className="text-xs text-slate-400 mt-1">前端调用时使用的标识,创建后不可修改。</div>
              </div>
              <div>
                <label className="block text-sm font-medium text-slate-700 mb-1">展示名</label>
                <input type="text" maxLength={128}
                       value={form.displayName}
                       onChange={e => update('displayName', e.target.value)}
                       placeholder="默认等于 model_id"
                       className="w-full px-3 py-2 text-sm border border-slate-200 rounded-lg focus:outline-none focus:ring-2 focus:ring-brand-200" />
              </div>
              <div>
                <label className="block text-sm font-medium text-slate-700 mb-1">Base URL <span className="text-red-500">*</span></label>
                <input type="text" maxLength={255} required
                       value={form.baseUrl}
                       onChange={e => update('baseUrl', e.target.value)}
                       placeholder="例如:https://your-resource.openai.azure.com"
                       className="w-full px-3 py-2 text-sm font-mono border border-slate-200 rounded-lg focus:outline-none focus:ring-2 focus:ring-brand-200" />
              </div>
              <div>
                <label className="block text-sm font-medium text-slate-700 mb-1">模型名 / 部署名 <span className="text-red-500">*</span></label>
                <input type="text" maxLength={128} required
                       value={form.modelName}
                       onChange={e => update('modelName', e.target.value)}
                       placeholder="Azure deployment 或 OpenAI 模型名"
                       className="w-full px-3 py-2 text-sm border border-slate-200 rounded-lg focus:outline-none focus:ring-2 focus:ring-brand-200" />
              </div>
              <div>
                <label className="block text-sm font-medium text-slate-700 mb-1">
                  API Key {modal !== 'create' && <span className="text-xs text-slate-400 font-normal">(留空=保持现有)</span>}
                  {modal === 'create' && <span className="text-red-500"> *</span>}
                </label>
                <div className="relative">
                  <input type={showKey ? 'text' : 'password'} maxLength={255}
                         value={form.apiKey}
                         onChange={e => update('apiKey', e.target.value)}
                         placeholder={modal === 'create' ? '大模型提供商的 API Key' : '留空则不修改现有 key'}
                         className="w-full pl-3 pr-10 py-2 text-sm font-mono border border-slate-200 rounded-lg focus:outline-none focus:ring-2 focus:ring-brand-200" />
                  <button type="button" onClick={() => setShowKey(s => !s)}
                          className="absolute right-2 top-1/2 -translate-y-1/2 text-slate-400 hover:text-slate-600 px-2 py-1 text-xs">
                    <i className={showKey ? 'fa-solid fa-eye-slash' : 'fa-solid fa-eye'} />
                  </button>
                </div>
              </div>
              <div className="flex items-center gap-2 pt-1">
                <input type="checkbox" id="isDefault"
                       checked={form.isDefault}
                       onChange={e => update('isDefault', e.target.checked)}
                       className="rounded border-slate-300 text-brand-500 focus:ring-brand-200" />
                <label htmlFor="isDefault" className="text-sm text-slate-700">设为默认模型</label>
                <span className="text-xs text-slate-400 ml-1">(direct_llm 未指定 model 时用这个)</span>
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