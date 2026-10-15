import { useEffect, useState } from 'react'
import { getBusinessInsights, fallbackInsights } from '../services/insightsService'
import { Loading } from '../components/common/Loading'

function Metric({ label, value, hint, tone = 'text-slate-800', icon }) {
  return <div className="rounded-xl border border-slate-200 bg-white p-5"><div className="flex items-center justify-between"><p className="text-xs text-slate-500">{label}</p><i className={`fas ${icon} text-slate-300`} /></div><p className={`mt-2 text-2xl font-semibold ${tone}`}>{value}</p><p className="mt-1 text-xs text-slate-400">{hint}</p></div>
}

function MonitoringInsightsPage() {
  const [data, setData] = useState(null)
  const [loading, setLoading] = useState(true)
  const [error, setError] = useState('')

  async function load() {
    setLoading(true); setError('')
    try { setData(await getBusinessInsights()) } catch (e) {
      setData({ ...fallbackInsights, total: 0, completed: 0, failed: 0, humanIntervention: 0, deliverables: 0, savedHours: null, topTypes: [], trend: [] })
      setError(e.message || '业务效果数据暂不可用')
    } finally { setLoading(false) }
  }
  useEffect(() => { load() }, [])

  const total = data?.total || 0
  const completionRate = total ? Math.round((data.completed / total) * 100) : 0
  const automationRate = total ? Math.round(((total - data.humanIntervention) / total) * 100) : 0

  return <section className="max-w-6xl space-y-5"><div className="flex flex-wrap items-start justify-between gap-4"><div><p className="text-xs font-semibold uppercase tracking-[0.16em] text-brand-600">执行监控</p><h1 className="mt-1 text-2xl font-semibold text-ink-900">业务效果</h1><p className="mt-2 text-sm text-slate-500">从任务完成、自动化程度和业务交付物三个维度衡量 Agent 的实际产出。</p></div><button onClick={load} className="rounded-lg border border-slate-200 px-3 py-2 text-sm text-slate-500 hover:bg-white"><i className="fas fa-rotate mr-1" />刷新</button></div>{error && <div className="rounded-lg border border-red-100 bg-red-50 px-4 py-3 text-sm text-red-700">{error}</div>}{loading ? <Loading text="计算业务效果..." /> : <><div className="grid gap-4 sm:grid-cols-2 xl:grid-cols-4"><Metric label="任务完成率" value={`${completionRate}%`} hint={`${data.completed} / ${total} 个任务已完成`} tone="text-emerald-600" icon="fa-circle-check" /><Metric label="自动化率" value={`${automationRate}%`} hint={`${data.humanIntervention} 个任务需要人工介入`} tone="text-brand-600" icon="fa-wand-magic-sparkles" /><Metric label="业务交付物" value={data.deliverables} hint="报告、文档、数据和应用产出" tone="text-violet-600" icon="fa-file-circle-check" /><Metric label="预计节省人力" value={data.savedHours == null ? '暂无数据' : `${data.savedHours} 小时`} hint="当前尚未接入节省人力统计源" tone="text-slate-500" icon="fa-clock" /></div><div className="grid gap-5 xl:grid-cols-[1.35fr_0.65fr]"><div className="rounded-xl border border-slate-200 bg-white p-5"><h2 className="font-semibold text-slate-800">自动化率趋势</h2><p className="mt-1 text-xs text-slate-400">接入历史运行聚合后展示</p>{data.trend?.length ? <div className="mt-8 flex h-48 items-end gap-3 border-b border-l border-slate-100 px-4 pb-0 pt-4">{data.trend.map((value, index) => <div key={`${value}-${index}`} className="flex h-full flex-1 flex-col items-center justify-end gap-2"><span className="text-xs text-slate-400">{value}%</span><div className="w-full max-w-10 rounded-t-md bg-brand-500" style={{ height: `${value}%` }} /></div>)}</div> : <p className="mt-10 text-sm text-slate-400">暂无历史趋势数据</p>}</div><div className="rounded-xl border border-slate-200 bg-white p-5"><h2 className="font-semibold text-slate-800">任务类型分布</h2><p className="mt-1 text-xs text-slate-400">按当前任务样本统计</p><div className="mt-6 space-y-4">{data.topTypes?.length ? data.topTypes.map((item) => <div key={item.label}><div className="mb-1 flex justify-between text-xs"><span className="text-slate-600">{item.label}</span><span className="text-slate-400">{item.value}%</span></div><div className="h-2 overflow-hidden rounded-full bg-slate-100"><div className={`h-full rounded-full ${item.color}`} style={{ width: `${item.value}%` }} /></div></div>) : <p className="text-sm text-slate-400">暂无任务类型数据</p>}</div></div></div><div className="rounded-xl border border-slate-200 bg-white p-5"><h2 className="font-semibold text-slate-800">业务优化建议</h2><p className="mt-2 text-sm text-slate-500">优化建议将在接入评估集和历史运行分析后生成。</p></div></>}</section>
}

export default MonitoringInsightsPage
