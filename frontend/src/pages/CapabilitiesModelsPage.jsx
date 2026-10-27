import { useEffect, useState } from 'react'
import { createModel, listModels } from '../services/modelService'
import { Loading, Empty } from '../components/common/Loading'

const fallbackModels = [
  { modelId: 'demo-gpt-4o', displayName: '通用分析模型', vendor: '模型网关', modelName: 'gpt-4o', baseUrl: 'https://api.openai.com/v1', isDefault: true, enabled: true },
  { modelId: 'demo-qwen-max', displayName: '中文业务模型', vendor: '模型网关', modelName: 'qwen-max', baseUrl: 'https://dashscope.aliyuncs.com/compatible-mode/v1', isDefault: false, enabled: true },
]

function CapabilitiesModelsPage() {
  const [models, setModels] = useState([])
  const [loading, setLoading] = useState(true)
  const [saving, setSaving] = useState(false)
  const [error, setError] = useState('')
  const [notice, setNotice] = useState('')
  const [form, setForm] = useState({ modelId: '', displayName: '', baseUrl: '', modelName: '', apiKey: '', isDefault: false })

  async function load() {
    setLoading(true); setError('')
    try { setModels(await listModels()) } catch (e) { setModels(fallbackModels); setNotice('当前展示本地示例模型，连接控制面后可管理真实通道。') } finally { setLoading(false) }
  }

  useEffect(() => { load() }, [])

  async function submit(event) {
    event.preventDefault()
    if (!form.modelId.trim() || !form.modelName.trim()) { setError('请填写模型标识和模型名称'); return }
    setSaving(true); setError(''); setNotice('')
    try { const created = await createModel({ ...form, modelId: form.modelId.trim(), modelName: form.modelName.trim(), displayName: form.displayName.trim() || form.modelId.trim() }); setModels((current) => [created, ...current]); setForm({ modelId: '', displayName: '', baseUrl: '', modelName: '', apiKey: '', isDefault: false }); setNotice('模型通道已添加。') } catch (e) { setError(e.message || '模型通道保存失败，当前账号可能没有管理权限。') } finally { setSaving(false) }
  }

  return <section className="max-w-6xl space-y-5"><div><p className="text-xs font-semibold uppercase tracking-[0.16em] text-brand-600">能力配置</p><h1 className="mt-1 text-2xl font-semibold text-ink-900">模型与通道</h1><p className="mt-2 text-sm text-slate-500">统一管理智能体和任务使用的模型通道，默认模型将作为未指定模型时的执行入口。</p></div>{notice && <div className="rounded-lg border border-brand-100 bg-brand-50 px-4 py-3 text-sm text-brand-700">{notice}</div>}{error && <div className="rounded-lg border border-red-100 bg-red-50 px-4 py-3 text-sm text-red-700">{error}</div>}<form onSubmit={submit} className="grid gap-3 rounded-xl border border-brand-100 bg-brand-50/50 p-4 md:grid-cols-2 xl:grid-cols-6"><input value={form.modelId} onChange={(e) => setForm({ ...form, modelId: e.target.value })} placeholder="模型标识，例如：sales-gpt" className="rounded-lg border border-slate-200 bg-white px-3 py-2 text-sm xl:col-span-2" /><input value={form.displayName} onChange={(e) => setForm({ ...form, displayName: e.target.value })} placeholder="显示名称" className="rounded-lg border border-slate-200 bg-white px-3 py-2 text-sm" /><input value={form.modelName} onChange={(e) => setForm({ ...form, modelName: e.target.value })} placeholder="服务商模型名" className="rounded-lg border border-slate-200 bg-white px-3 py-2 text-sm" /><input value={form.baseUrl} onChange={(e) => setForm({ ...form, baseUrl: e.target.value })} placeholder="Base URL" className="rounded-lg border border-slate-200 bg-white px-3 py-2 text-sm xl:col-span-2" /><input type="password" value={form.apiKey} onChange={(e) => setForm({ ...form, apiKey: e.target.value })} placeholder="API Key（仅提交时使用）" className="rounded-lg border border-slate-200 bg-white px-3 py-2 text-sm xl:col-span-2" /><label className="flex items-center gap-2 px-1 text-sm text-slate-600"><input type="checkbox" checked={form.isDefault} onChange={(e) => setForm({ ...form, isDefault: e.target.checked })} />设为默认模型</label><button disabled={saving} className="rounded-lg bg-slate-900 px-4 py-2 text-sm font-medium text-white disabled:bg-slate-300">{saving ? '保存中…' : '添加通道'}</button></form>{loading ? <Loading text="加载模型通道..." /> : models.length === 0 ? <Empty text="暂无模型通道" /> : <div className="grid gap-4 md:grid-cols-2">{models.map((model) => <article key={model.modelId || model.id} className="rounded-xl border border-slate-200 bg-white p-5 shadow-sm"><div className="flex items-start justify-between gap-3"><div className="flex min-w-0 items-center gap-3"><div className="flex h-10 w-10 items-center justify-center rounded-xl bg-violet-50 text-violet-600"><i className="fas fa-microchip" /></div><div className="min-w-0"><h2 className="truncate font-semibold text-slate-800">{model.displayName || model.modelId}</h2><p className="truncate text-xs text-slate-400">{model.modelName || model.modelId}</p></div></div>{model.isDefault && <span className="rounded-full bg-emerald-50 px-2 py-1 text-xs text-emerald-700">默认</span>}</div><dl className="mt-5 space-y-2 border-t border-slate-100 pt-4 text-sm"><div className="flex justify-between gap-4"><dt className="text-slate-400">服务商</dt><dd className="truncate text-slate-600">{model.vendor || '未识别'}</dd></div><div className="flex justify-between gap-4"><dt className="text-slate-400">模型通道</dt><dd className="truncate text-slate-600">{model.baseUrl || '由平台网关管理'}</dd></div></dl><p className="mt-4 text-xs text-slate-400">密钥由后端统一管理，页面不回显完整凭证。</p></article>)}</div>}</section>
}

export default CapabilitiesModelsPage
