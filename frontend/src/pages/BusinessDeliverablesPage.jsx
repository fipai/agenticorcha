import { useState } from 'react'
import { Link } from 'react-router-dom'
import { useArtifacts } from '../hooks/useData'
import { Loading, Empty, Error } from '../components/common/Loading'

const types = ['', '报告', '文档', '数据集', '指标', '应用', 'API 返回结果']

function BusinessDeliverablesPage() {
  const [type, setType] = useState('')
  const [keyword, setKeyword] = useState('')
  const { data, loading, error, refetch } = useArtifacts()
  const deliverables = (data || []).filter((item) => {
    const text = `${item.title || item.name || ''} ${item.type || ''}`.toLowerCase()
    return (!type || item.type === type) && text.includes(keyword.toLowerCase())
  })

  if (loading) return <Loading text="加载业务交付物..." />
  if (error) return <Error message={error.message} onRetry={refetch} />

  return <section className="max-w-6xl space-y-5"><div className="flex items-start justify-between"><div><p className="text-xs font-semibold uppercase tracking-[0.16em] text-brand-600">任务中心</p><h1 className="mt-1 text-2xl font-semibold text-ink-900">业务交付物</h1><p className="mt-2 text-sm text-slate-500">任务最终交付的报告、文档、数据、指标、应用和 API 结果。</p></div><Link to="/tasks" className="rounded-lg border border-slate-200 px-3 py-2 text-sm text-slate-600 hover:bg-white"><i className="fas fa-arrow-left mr-2" />返回任务看板</Link></div><div className="flex flex-wrap items-center gap-3 rounded-xl border border-slate-200 bg-white p-4"><div className="flex flex-wrap gap-1">{types.map((item) => <button key={item || 'all'} onClick={() => setType(item)} className={`rounded-full px-3 py-1.5 text-xs font-medium ${type === item ? 'bg-brand-500 text-white' : 'bg-slate-100 text-slate-500 hover:bg-slate-200'}`}>{item || '全部'}</button>)}</div><div className="relative ml-auto w-56"><i className="fas fa-search absolute left-3 top-1/2 -translate-y-1/2 text-sm text-slate-400" /><input value={keyword} onChange={(e) => setKeyword(e.target.value)} placeholder="搜索交付物" className="w-full rounded-lg border border-slate-200 py-2 pl-9 pr-3 text-sm outline-none focus:border-brand-400" /></div></div>{deliverables.length === 0 ? <Empty text="暂无匹配的业务交付物" /> : <div className="grid gap-4 md:grid-cols-2 xl:grid-cols-3">{deliverables.map((item) => <article key={item.id} className="rounded-xl border border-slate-200 bg-white p-5 shadow-sm transition hover:border-brand-200 hover:shadow-md"><div className="flex items-start justify-between gap-3"><div className="flex h-11 w-11 items-center justify-center rounded-xl bg-brand-50 text-brand-600"><i className={`fas ${item.icon || 'fa-file-lines'}`} /></div><span className="rounded-full bg-slate-100 px-2 py-1 text-xs text-slate-500">{item.type || '业务交付物'}</span></div><h2 className="mt-4 truncate font-semibold text-slate-800">{item.title || item.name}</h2><p className="mt-2 text-sm text-slate-500">{item.description || '由任务执行生成，可预览、下载或继续交付。'}</p><div className="mt-5 flex items-center justify-between border-t border-slate-100 pt-3 text-xs text-slate-400"><span>{item.time || '最近生成'}</span><button className="font-medium text-brand-600 hover:text-brand-700">查看结果 <i className="fas fa-arrow-right ml-1" /></button></div></article>)}</div>}</section>
}

export default BusinessDeliverablesPage
