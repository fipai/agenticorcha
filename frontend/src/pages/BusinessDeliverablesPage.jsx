import { useEffect, useState } from 'react'
import { Link } from 'react-router-dom'
import { useArtifacts } from '../hooks/useData'
import { Loading, Empty } from '../components/common/Loading'
import { listBusinessDeliverables } from '../services/taskCenterService'

const types = ['', 'REPORT', 'DOCUMENT', 'DATASET', 'METRIC', 'APPLICATION', 'API_RESPONSE']
const typeLabels = { REPORT: '报告', DOCUMENT: '文档', DATASET: '数据集', METRIC: '指标', APPLICATION: '应用', API_RESPONSE: 'API 返回结果' }

function BusinessDeliverablesPage() {
  const [type, setType] = useState('')
  const [keyword, setKeyword] = useState('')
  const [page, setPage] = useState(1)
  const [hasNext, setHasNext] = useState(false)
  const [total, setTotal] = useState(0)
  const legacy = useArtifacts()
  const [deliverables, setDeliverables] = useState([])
  const [loading, setLoading] = useState(true)
  const [demo, setDemo] = useState(false)
  const [source, setSource] = useState('control-plane')

  useEffect(() => {
    setLoading(true)
    listBusinessDeliverables({ page, pageSize: 20, type, keyword }).then((data) => {
      const items = Array.isArray(data) ? data : data.items || []
      setDeliverables(items)
      setTotal(Array.isArray(data) ? items.length : data.total || 0)
      setHasNext(!Array.isArray(data) && Boolean(data.hasNext))
      setSource('control-plane')
      setDemo(false)
    }).catch(() => {
      setDeliverables(legacy.data || [])
      setTotal(legacy.data?.length || 0)
      setHasNext(false)
      setSource('legacy')
      setDemo(true)
    }).finally(() => setLoading(false))
  }, [page, type, keyword])

  useEffect(() => { if (source === 'legacy' && !legacy.loading && legacy.data?.length) setDeliverables(legacy.data) }, [source, legacy.loading, legacy.data])

  const filtered = deliverables.filter((item) => {
    const text = `${item.title || item.name || ''} ${item.type || ''} ${item.taskName || ''}`.toLowerCase()
    return (!type || item.type === type) && text.includes(keyword.toLowerCase())
  })

  function resourceUri(item) {
    return item.resourceUri || item.resource_uri || item.url || item.fileUrl || ''
  }

  if (loading) return <Loading text="加载业务交付物..." />

  return <section className="max-w-6xl space-y-5"><div className="flex items-start justify-between"><div><p className="text-xs font-semibold uppercase tracking-[0.16em] text-brand-600">任务中心</p><h1 className="mt-1 text-2xl font-semibold text-ink-900">业务交付物</h1><p className="mt-2 text-sm text-slate-500">任务最终交付的报告、文档、数据、指标、应用和 API 结果。</p></div><Link to="/tasks" className="rounded-lg border border-slate-200 px-3 py-2 text-sm text-slate-600 hover:bg-white"><i className="fas fa-arrow-left mr-2" />返回任务看板</Link></div>{demo && <div className="rounded-lg border border-brand-100 bg-brand-50 px-4 py-3 text-sm text-brand-700">控制面暂不可用，当前展示旧产出物数据。</div>}<div className="flex flex-wrap items-center gap-3 rounded-xl border border-slate-200 bg-white p-4"><div className="flex flex-wrap gap-1">{types.map((item) => <button key={item || 'all'} onClick={() => { setType(item); setPage(1) }} className={`rounded-full px-3 py-1.5 text-xs font-medium ${type === item ? 'bg-brand-500 text-white' : 'bg-slate-100 text-slate-500 hover:bg-slate-200'}`}>{item ? typeLabels[item] : '全部'}</button>)}</div><div className="relative ml-auto w-56"><i className="fas fa-search absolute left-3 top-1/2 -translate-y-1/2 text-sm text-slate-400" /><input value={keyword} onChange={(e) => { setKeyword(e.target.value); setPage(1) }} placeholder="搜索交付物" className="w-full rounded-lg border border-slate-200 py-2 pl-9 pr-3 text-sm outline-none focus:border-brand-400" /></div></div>{filtered.length === 0 ? <Empty text="暂无匹配的业务交付物" /> : <div className="grid gap-4 md:grid-cols-2 xl:grid-cols-3">{filtered.map((item) => { const uri = resourceUri(item); return <article key={item.id || `${item.taskId}-${item.name}`} className="rounded-xl border border-slate-200 bg-white p-5 shadow-sm transition hover:border-brand-200 hover:shadow-md"><div className="flex items-start justify-between gap-3"><div className="flex h-11 w-11 items-center justify-center rounded-xl bg-brand-50 text-brand-600"><i className="fas fa-file-lines" /></div><span className="rounded-full bg-slate-100 px-2 py-1 text-xs text-slate-500">{typeLabels[item.type] || item.type || '业务交付物'}</span></div><h2 className="mt-4 truncate font-semibold text-slate-800">{item.title || item.name}</h2><p className="mt-2 text-sm text-slate-500">{item.taskName || item.description || '由任务执行生成，可预览、下载或继续交付。'}</p><div className="mt-4 flex flex-wrap gap-2">{uri ? <><a href={uri} target="_blank" rel="noreferrer" className="rounded-lg border border-brand-200 px-3 py-1.5 text-xs font-medium text-brand-700 hover:bg-brand-50"><i className="fas fa-arrow-up-right-from-square mr-1" />打开</a><a href={uri} download className="rounded-lg border border-slate-200 px-3 py-1.5 text-xs font-medium text-slate-600 hover:bg-slate-50"><i className="fas fa-download mr-1" />下载</a></> : <span className="rounded-lg bg-slate-50 px-3 py-1.5 text-xs text-slate-400">生成物地址待回写</span>}</div><div className="mt-4 flex items-center justify-between border-t border-slate-100 pt-3 text-xs text-slate-400"><span>{item.status || item.time || '最近生成'}</span>{item.taskId ? <Link to={`/tasks/${item.taskId}`} className="font-medium text-brand-600 hover:text-brand-700">查看任务 <i className="fas fa-arrow-right ml-1" /></Link> : <span className="text-slate-400">历史产出物</span>}</div></article> })}</div>}<div className="flex items-center justify-between text-sm text-slate-500"><span>共 {total} 个交付物</span>{source === 'control-plane' && <div className="flex gap-2"><button disabled={page <= 1} onClick={() => setPage((value) => value - 1)} className="rounded-lg border border-slate-200 px-3 py-1.5 disabled:cursor-not-allowed disabled:opacity-40">上一页</button><button disabled={!hasNext} onClick={() => setPage((value) => value + 1)} className="rounded-lg border border-slate-200 px-3 py-1.5 disabled:cursor-not-allowed disabled:opacity-40">下一页</button></div>}</div></section>
}

export default BusinessDeliverablesPage
