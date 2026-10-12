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
  const [demo, setDemo] = useState(false)

  async function load() {
    setLoading(true); setError(''); setDemo(false)
    try { setData(await getBusinessInsights()) } catch (e) { setData(fallbackInsights); setDemo(true) } finally { setLoading(false) }
  }
  useEffect(() => { load() }, [])

  const total = data?.total || 0
  const completionRate = total ? Math.round((data.completed / total) * 100) : 0
  const automationRate = total ? Math.round(((total - data.humanIntervention) / total) * 100) : 0
  const maxTrend = Math.max(...(data?.trend || [1]))

  return <section className="max-w-6xl space-y-5"><div className="flex flex-wrap items-start justify-between gap-4"><div><p className="text-xs font-semibold uppercase tracking-[0.16em] text-brand-600">执行监控</p><h1 className="mt-1 text-2xl font-semibold text-ink-900">业务效果</h1><p className="mt-2 text-sm text-slate-500">从任务完成、自动化程度和业务交付物三个维度衡量 Agent 的实际产出。</p></div><button onClick={load} className="rounded-lg border border-slate-200 px-3 py-2 text-sm text-slate-500 hover:bg-white"><i className="fas fa-rotate mr-1" />刷新</button></div>{demo && <div className="rounded-lg border border-brand-100 bg-brand-50 px-4 py-3 text-sm text-brand-700">当前展示演示指标，接入任务控制面后将自动替换为真实数据。</div>}{error && <div className="rounded-lg border border-red-100 bg-red-50 px-4 py-3 text-sm text-red-700">{error}</div>}{loading ? <Loading text="计算业务效果..." /> : <><div className="grid gap-4 sm:grid-cols-2 xl:grid-cols-4"><Metric label="任务完成率" value={`${completionRate}%`} hint={`${data.completed} / ${total} 个任务已完成`} tone="text-emerald-600" icon="fa-circle-check" /><Metric label="自动化率" value={`${automationRate}%`} hint={`${data.humanIntervention} 个任务需要人工介入`} tone="text-brand-600" icon="fa-wand-magic-sparkles" /><Metric label="业务交付物" value={data.deliverables} hint="报告、文档、数据和应用产出" tone="text-violet-600" icon="fa-file-circle-check" /><Metric label="预计节省人力" value={`${data.savedHours} 小时`} hint="按任务类型和执行时长估算" tone="text-amber-600" icon="fa-clock" /></div><div className="grid gap-5 xl:grid-cols-[1.35fr_0.65fr]"><div className="rounded-xl border border-slate-200 bg-white p-5"><div className="flex items-center justify-between"><div><h2 className="font-semibold text-slate-800">自动化率趋势</h2><p className="mt-1 text-xs text-slate-400">最近 7 天</p></div><span className="rounded-full bg-emerald-50 px-2 py-1 text-xs text-emerald-700">持续提升</span></div><div className="mt-8 flex h-48 items-end gap-3 border-b border-l border-slate-100 px-4 pb-0 pt-4">{(data.trend || []).map((value, index) => <div key={`${value}-${index}`} className="flex h-full flex-1 flex-col items-center justify-end gap-2"><span className="text-xs text-slate-400">{value}%</span><div className="w-full max-w-10 rounded-t-md bg-brand-500 transition-all" style={{ height: `${Math.max(10, (value / maxTrend) * 78)}%` }} /><span className="text-[11px] text-slate-400">{['一', '二', '三', '四', '五', '六', '日'][index]}</span></div>)}</div></div><div className="rounded-xl border border-slate-200 bg-white p-5"><h2 className="font-semibold text-slate-800">任务类型分布</h2><p className="mt-1 text-xs text-slate-400">按完成任务量统计</p><div className="mt-6 space-y-4">{(data.topTypes || []).map((item) => <div key={item.label}><div className="mb-1 flex justify-between text-xs"><span className="text-slate-600">{item.label}</span><span className="text-slate-400">{item.value}%</span></div><div className="h-2 overflow-hidden rounded-full bg-slate-100"><div className={`h-full rounded-full ${item.color}`} style={{ width: `${item.value}%` }} /></div></div>)}</div></div></div><div className="rounded-xl border border-slate-200 bg-white p-5"><div className="flex items-center justify-between"><div><h2 className="font-semibold text-slate-800">业务优化建议</h2><p className="mt-1 text-xs text-slate-400">基于近期任务执行表现</p></div><i className="fas fa-lightbulb text-amber-400" /></div><div className="mt-4 grid gap-3 md:grid-cols-3"><div className="rounded-lg bg-emerald-50 p-4"><p className="text-sm font-medium text-emerald-800">扩大自动执行范围</p><p className="mt-2 text-xs leading-5 text-emerald-700">分析任务自动化率较高，可将相似的日报任务批量纳入定时调度。</p></div><div className="rounded-lg bg-amber-50 p-4"><p className="text-sm font-medium text-amber-800">减少审核等待</p><p className="mt-2 text-xs leading-5 text-amber-700">审核任务占比偏高，建议为低风险交付物增加自动发布规则。</p></div><div className="rounded-lg bg-violet-50 p-4"><p className="text-sm font-medium text-violet-800">沉淀交付模板</p><p className="mt-2 text-xs leading-5 text-violet-700">高频产出的报告和数据集适合沉淀为任务模板，减少重复配置。</p></div></div></div></>}</section>
}

export default MonitoringInsightsPage
