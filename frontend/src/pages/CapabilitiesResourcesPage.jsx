import { useEffect, useState } from 'react'
import { createManagedResource, listManagedResources } from '../services/capabilityService'
import DemoDataChip from '../components/common/DemoDataChip'
import { Loading, Empty } from '../components/common/Loading'

const tabs = [
  { key: 'knowledge', label: '知识库', icon: 'fa-book-open' },
  { key: 'dataset', label: '数据集', icon: 'fa-table' },
  { key: 'component', label: '组件', icon: 'fa-cubes' },
]

function CapabilitiesResourcesPage() {
  const [type, setType] = useState('knowledge')
  const [resources, setResources] = useState([])
  const [keyword, setKeyword] = useState('')
  const [form, setForm] = useState({ name: '', description: '' })
  const [loading, setLoading] = useState(true)
  const [saving, setSaving] = useState(false)
  const [error, setError] = useState('')

  async function load(selectedType = type) {
    setLoading(true)
    setError('')
    try {
      setResources(await listManagedResources(selectedType))
    } catch (e) {
      setError(e.message || '资源加载失败')
    } finally {
      setLoading(false)
    }
  }

  useEffect(() => { load(type) }, [type])

  async function submit(event) {
    event.preventDefault()
    if (!form.name.trim()) return
    setSaving(true)
    setError('')
    try {
      await createManagedResource({ name: form.name.trim(), description: form.description.trim(), resource_type: type, config: {} })
      setForm({ name: '', description: '' })
      await load(type)
    } catch (e) {
      setError(e.message || '资源创建失败')
    } finally {
      setSaving(false)
    }
  }

  const filtered = resources.filter((resource) => `${resource.name || ''} ${resource.title || ''} ${resource.description || ''}`.toLowerCase().includes(keyword.toLowerCase()))

  return (
    <section className="max-w-6xl space-y-5">
      <div><p className="text-xs font-semibold uppercase tracking-[0.16em] text-brand-600">能力配置</p><h1 className="mt-1 text-2xl font-semibold text-ink-900">资源</h1><p className="mt-2 text-sm text-slate-500">统一管理智能体和任务使用的数据、知识与业务组件。</p></div>
      <div className="flex gap-1 border-b border-slate-200">{tabs.map((tab) => <button key={tab.key} onClick={() => setType(tab.key)} className={`px-4 py-2 text-sm font-medium ${type === tab.key ? 'border-b-2 border-brand-500 text-brand-600' : 'text-slate-500 hover:text-slate-700'}`}><i className={`fas ${tab.icon} mr-2`} />{tab.label}</button>)}</div>
      <form onSubmit={submit} className="grid gap-3 rounded-xl border border-brand-100 bg-brand-50/50 p-4 md:grid-cols-[1fr_1.5fr_auto]"><input value={form.name} onChange={(e) => setForm({ ...form, name: e.target.value })} placeholder="资源名称" className="rounded-lg border border-slate-200 bg-white px-3 py-2 text-sm outline-none focus:border-brand-400" /><input value={form.description} onChange={(e) => setForm({ ...form, description: e.target.value })} placeholder="资源描述" className="rounded-lg border border-slate-200 bg-white px-3 py-2 text-sm outline-none focus:border-brand-400" /><button disabled={saving || !form.name.trim()} className="rounded-lg bg-slate-900 px-4 py-2 text-sm font-medium text-white disabled:bg-slate-300">{saving ? '创建中…' : '创建资源'}</button></form>
      <div className="flex items-center justify-between gap-3"><div className="relative max-w-sm flex-1"><i className="fas fa-search absolute left-3 top-1/2 -translate-y-1/2 text-sm text-slate-400" /><input value={keyword} onChange={(e) => setKeyword(e.target.value)} placeholder="搜索资源" className="w-full rounded-lg border border-slate-200 bg-white py-2 pl-9 pr-3 text-sm outline-none focus:border-brand-400" /></div><button onClick={() => load(type)} className="rounded-lg border border-slate-200 px-3 py-2 text-sm text-slate-500 hover:bg-white"><i className="fas fa-rotate mr-1" />刷新</button></div>
      {error && <div className="rounded-lg border border-red-100 bg-red-50 px-4 py-3 text-sm text-red-700">{error}</div>}
      {loading ? <Loading text="加载资源..." /> : filtered.length === 0 ? <Empty text="暂无匹配的资源" /> : <div className="grid gap-4 md:grid-cols-2 xl:grid-cols-3">{filtered.map((resource) => <article key={resource.id || resource.resourceId} className="rounded-xl border border-slate-200 bg-white p-5 shadow-sm"><div className="flex items-center gap-3"><div className="flex h-10 w-10 items-center justify-center rounded-xl bg-slate-100 text-slate-600"><i className={`fas ${tabs.find((tab) => tab.key === type)?.icon}`} /></div><div className="min-w-0"><h2 className="truncate font-semibold text-slate-800 flex items-center gap-2">{resource.name || resource.title}{resource.dataSource === 'DEMO' && <DemoDataChip />}</h2><p className="text-xs text-slate-400">{resource.resource_type || type}</p></div></div><p className="mt-4 text-sm text-slate-500">{resource.description || resource.meta || '暂无描述'}</p></article>)}</div>}
    </section>
  )
}

export default CapabilitiesResourcesPage
