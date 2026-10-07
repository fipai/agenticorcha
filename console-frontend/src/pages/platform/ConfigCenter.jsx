import { useState, useMemo } from 'react'
import { api } from '../../services/api'
import { useApi } from '../../hooks/useApi'
import { Loading } from '../../components/common/Loading'
import { ErrorState } from '../../components/common/ErrorState'
import { InlineMessage } from '../../components/common/InlineMessage'

const TITLE = '⚙️ 配置中心'
const DESC = '平台级 KV 配置 — feature flags / 阈值 / 灰度比例 / 敏感凭证(P2-7)'

const TYPE_OPTIONS = [
  { v: 'str',   label: 'str' },
  { v: 'int',   label: 'int' },
  { v: 'float', label: 'float' },
  { v: 'bool',  label: 'bool' },
  { v: 'json',  label: 'json' },
]

const CATEGORY_PALETTE = {
  general:     'bg-slate-50 text-slate-700 border-slate-100',
  rag:         'bg-violet-50 text-violet-700 border-violet-100',
  llm:         'bg-amber-50 text-amber-700 border-amber-100',
  feature:     'bg-emerald-50 text-emerald-700 border-emerald-100',
  limit:       'bg-sky-50 text-sky-700 border-sky-100',
  alert:       'bg-red-50 text-red-700 border-red-100',
}

export default function ConfigCenter() {
  const [keyword, setKeyword] = useState('')
  const [categoryFilter, setCategoryFilter] = useState('')
  const [editing, setEditing] = useState(null)  // null | 'new' | config
  const [busy, setBusy] = useState(false)
  const [msg, setMsg] = useState('')

  const path = useMemo(() => {
    const qs = new URLSearchParams()
    if (categoryFilter) qs.set('category', categoryFilter)
    return `/api/v1/config/kv${qs.toString() ? '?' + qs : ''}`
  }, [categoryFilter])

  const { data, loading, error, reload } = useApi(path, [path])
  const items = data?.items || []

  function load() { reload() }

  const categories = Array.from(new Set(items.map(i => i.category))).sort()

  const filtered = items.filter(it => {
    if (keyword) {
      const k = keyword.toLowerCase()
      if (!it.key.toLowerCase().includes(k) &&
          !(it.description || '').toLowerCase().includes(k)) return false
    }
    return true
  })

  // 按 category 分组
  const grouped = filtered.reduce((acc, it) => {
    const c = it.category || 'general'
    if (!acc[c]) acc[c] = []
    acc[c].push(it)
    return acc
  }, {})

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
            <i className="fa-solid fa-plus" /> 新建 key
          </button>
          <button onClick={load}
                  className="px-3 py-1.5 text-slate-500 hover:text-brand-500 text-sm border border-slate-200 rounded-lg">
            <i className="fa-solid fa-rotate mr-1" /> 刷新
          </button>
        </div>
      </div>

      <div className="bg-white rounded-xl border border-slate-200 overflow-hidden">
        <div className="px-5 py-3 border-b border-slate-100 flex items-center gap-3 flex-wrap">
          <div className="flex-1 max-w-sm relative">
            <i className="fa-solid fa-search absolute left-3 top-1/2 -translate-y-1/2 text-slate-400 text-sm" />
            <input type="text" placeholder="搜索 key / description"
                   value={keyword}
                   onChange={e => setKeyword(e.target.value)}
                   onKeyDown={e => e.key === 'Enter' && load()}
                   className="w-full pl-9 pr-3 py-2 text-sm border border-slate-200 rounded-lg focus:outline-none focus:ring-2 focus:ring-brand-200" />
          </div>
          <select value={categoryFilter} onChange={e => setCategoryFilter(e.target.value)}
                  className="px-2 py-1 text-sm border border-slate-200 rounded-lg">
            <option value="">全部分类</option>
            {categories.map(c => <option key={c} value={c}>{c}</option>)}
          </select>
          <div className="text-xs text-slate-500">共 {filtered.length} 条</div>
        </div>

        {error ? (
          <div className="px-5 py-4"><ErrorState error={`加载失败:${error}`} onRetry={reload} /></div>
        ) : loading ? (
          <Loading className="px-5 py-12" />
        ) : filtered.length === 0 ? (
          <div className="px-5 py-10 text-center text-slate-400 text-sm">
            暂无配置 · 点右上角「新建 key」开始
          </div>
        ) : (
          <div className="divide-y divide-slate-100">
            {Object.entries(grouped).map(([cat, list]) => (
              <div key={cat}>
                <div className={`px-5 py-2 ${CATEGORY_PALETTE[cat] || CATEGORY_PALETTE.general} border-y`}>
                  <span className="text-xs font-semibold uppercase tracking-wider">{cat}</span>
                  <span className="ml-2 text-xs opacity-70">({list.length} 项)</span>
                </div>
                <table className="w-full text-sm">
                  <tbody className="divide-y divide-slate-100">
                    {list.map(it => (
                      <tr key={it.key} className="hover:bg-slate-50">
                        <td className="px-5 py-3 w-1/3">
                          <div className="font-mono text-xs text-slate-800">{it.key}</div>
                          {it.description && (
                            <div className="text-xs text-slate-500 mt-0.5">{it.description}</div>
                          )}
                        </td>
                        <td className="px-5 py-3">
                          {it.isSecret ? (
                            <span className="font-mono text-sm text-slate-500">
                              <i className="fa-solid fa-eye-slash mr-1" />
                              {it.value}
                            </span>
                          ) : (
                            <code className="text-sm text-slate-700">
                              {it.valueType === 'json'
                                ? <pre className="text-xs whitespace-pre-wrap">{JSON.stringify(it.typedValue, null, 2)}</pre>
                                : String(it.typedValue ?? it.value)}
                            </code>
                          )}
                        </td>
                        <td className="px-5 py-3 text-xs">
                          <span className="px-2 py-0.5 bg-slate-100 text-slate-600 rounded font-mono">
                            {it.valueType}
                          </span>
                          {it.isSecret && (
                            <span className="ml-1 px-2 py-0.5 bg-red-50 text-red-700 border border-red-100 rounded text-xs">
                              <i className="fa-solid fa-lock mr-1" />secret
                            </span>
                          )}
                        </td>
                        <td className="px-5 py-3 text-xs text-slate-500">
                          {it.updatedBy && <div>by <span className="font-mono">{it.updatedBy}</span></div>}
                          {it.updatedAt && <div>{new Date(it.updatedAt).toLocaleString()}</div>}
                        </td>
                        <td className="px-5 py-3 text-right whitespace-nowrap">
                          <button onClick={async () => {
                            // 详情读真实 value
                            try {
                              const detail = await api.get(`/api/v1/config/kv/${encodeURIComponent(it.key)}`)
                              setEditing(detail)
                            } catch (e) { alert(e.message) }
                          }} className="px-2 py-1 text-xs text-brand-600 hover:bg-brand-50 rounded">
                            <i className="fa-solid fa-pen" /> 编辑
                          </button>
                          <button onClick={async () => {
                            if (!confirm(`确认删除 ${it.key}?`)) return
                            try {
                              await api.del(`/api/v1/config/kv/${encodeURIComponent(it.key)}`)
                              setMsg(`✅ 已删除 ${it.key}`)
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
              </div>
            ))}
          </div>
        )}
      </div>

      {msg && <InlineMessage kind="success">{msg}</InlineMessage>}

      {editing && (
        <ConfigEditor config={editing === 'new' ? null : editing}
                      onClose={() => setEditing(null)}
                      onSaved={async () => {
                        setEditing(null)
                        await load()
                      }} />
      )}
    </div>
  )
}

function ConfigEditor({ config, onClose, onSaved }) {
  const isNew = !config
  const [key, setKey] = useState(config?.key || '')
  const [value, setValue] = useState(config?.value ?? '')
  const [valueType, setValueType] = useState(config?.valueType || 'str')
  const [description, setDescription] = useState(config?.description || '')
  const [category, setCategory] = useState(config?.category || 'general')
  const [isSecret, setIsSecret] = useState(config?.isSecret || false)

  async function save() {
    if (!key.trim()) { alert('key 不能为空'); return }
    // 如果是 json 类型,前端必须保证 value 是合法 JSON
    if (valueType === 'json' && value.trim()) {
      try { JSON.parse(value) }
      catch { alert('value 不是合法 JSON'); return }
    }
    const body = {
      value: valueType === 'bool'
        ? (value === 'true' || value === '1' ? 'true' : 'false')
        : value,
      valueType, description, category, isSecret,
      updatedBy: 'admin',
    }
    try {
      await api.put(`/api/v1/config/kv/${encodeURIComponent(key.trim())}`, body)
      onSaved()
    } catch (e) {
      alert('保存失败:' + (e.message || e))
    }
  }

  return (
    <div className="fixed inset-0 bg-slate-900/40 flex items-center justify-center z-50 p-4"
         onClick={onClose}>
      <div className="bg-white rounded-xl shadow-xl max-w-xl w-full max-h-[90vh] overflow-y-auto"
           onClick={e => e.stopPropagation()}>
        <div className="px-6 py-4 border-b border-slate-100 flex items-center justify-between">
          <h3 className="text-lg font-semibold text-slate-800">
            {isNew ? '新建配置' : `编辑配置 — ${config.key}`}
          </h3>
          <button onClick={onClose} className="text-slate-400 hover:text-slate-600">
            <i className="fa-solid fa-xmark" />
          </button>
        </div>
        <div className="px-6 py-5 space-y-4">
          <Field label="key *" hint="命名建议 section.sub.item">
            <input value={key} onChange={e => setKey(e.target.value)} disabled={!isNew}
                   className="w-full px-3 py-2 text-sm border border-slate-200 rounded-lg font-mono disabled:bg-slate-100" />
          </Field>
          <div className="grid grid-cols-2 gap-3">
            <Field label="value type">
              <select value={valueType} onChange={e => setValueType(e.target.value)}
                      className="w-full px-3 py-2 text-sm border border-slate-200 rounded-lg">
                {TYPE_OPTIONS.map(o => <option key={o.v} value={o.v}>{o.label}</option>)}
              </select>
            </Field>
            <Field label="category">
              <input value={category} onChange={e => setCategory(e.target.value)}
                     list="cat-suggestions"
                     className="w-full px-3 py-2 text-sm border border-slate-200 rounded-lg" />
              <datalist id="cat-suggestions">
                <option value="general" />
                <option value="rag" />
                <option value="llm" />
                <option value="feature" />
                <option value="limit" />
                <option value="alert" />
              </datalist>
            </Field>
          </div>
          <Field label="value" hint={valueType === 'json' ? '必须是合法 JSON 字符串' : ''}>
            {valueType === 'bool' ? (
              <select value={value || 'false'} onChange={e => setValue(e.target.value)}
                      className="w-full px-3 py-2 text-sm border border-slate-200 rounded-lg">
                <option value="true">true</option>
                <option value="false">false</option>
              </select>
            ) : valueType === 'json' ? (
              <textarea value={value} onChange={e => setValue(e.target.value)} rows={6}
                        className="w-full px-3 py-2 text-sm border border-slate-200 rounded-lg font-mono" />
            ) : (
              <input value={value} onChange={e => setValue(e.target.value)}
                     type={valueType === 'int' || valueType === 'float' ? 'number' : 'text'}
                     className="w-full px-3 py-2 text-sm border border-slate-200 rounded-lg" />
            )}
          </Field>
          <Field label="description">
            <input value={description} onChange={e => setDescription(e.target.value)}
                   className="w-full px-3 py-2 text-sm border border-slate-200 rounded-lg" />
          </Field>
          <label className="flex items-center gap-2 text-sm text-slate-700">
            <input type="checkbox" checked={isSecret} onChange={e => setIsSecret(e.target.checked)}
                   className="rounded border-slate-300" />
            <i className="fa-solid fa-lock text-amber-500" /> 标记为 secret(列表返回 ***)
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