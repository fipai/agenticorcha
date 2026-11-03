import { useEffect, useState } from 'react'
import { getRuntimeOverview } from '../services/monitoringService'
import { Loading } from '../components/common/Loading'
import { NotConnected } from '../components/common/NotConnected'

function Metric({ label, value, hint, tone = 'text-slate-800', notConnected }) {
  return (
    <div className="rounded-xl border border-slate-200 bg-white p-5">
      <p className="text-xs text-slate-500">{label}</p>
      <p className={`mt-2 text-2xl font-semibold ${tone}`}>{value}</p>
      {notConnected && (
        <div className="mt-1">
          <NotConnected inline reason={notConnected} />
        </div>
      )}
      {hint && <p className="mt-1 text-xs text-slate-400">{hint}</p>}
    </div>
  )
}

function MonitoringOverviewPage() {
  const [data, setData] = useState(null)
  const [loading, setLoading] = useState(true)
  const [error, setError] = useState('')

  async function load() {
    setLoading(true); setError('')
    try { setData(await getRuntimeOverview()) } catch (e) { setError(e.message || '执行总览加载失败') } finally { setLoading(false) }
  }
  useEffect(() => { load() }, [])

  // null = 未接入（控制面没有这个比率的分母），0 = 真实的 0。两者不能混。
  const noTerminalRuns = '租户内还没有终态执行记录'
  const successRate = data?.successRate ?? null
  const errorRate = data?.errorRate ?? null
  const fmtPct = (n) => (n == null ? '未接入' : `${(n * 100).toFixed(2)}%`)

  return <section className="max-w-6xl space-y-5"><div className="flex items-start justify-between"><div><p className="text-xs font-semibold uppercase tracking-[0.16em] text-brand-600">执行监控</p><h1 className="mt-1 text-2xl font-semibold text-ink-900">执行总览</h1><p className="mt-2 text-sm text-slate-500">查看任务执行状态和基于控制面事实计算的运行指标。</p></div><button onClick={load} className="rounded-lg border border-slate-200 px-3 py-2 text-sm text-slate-500 hover:bg-white"><i className="fas fa-rotate mr-1" />刷新</button></div>{error && <div className="rounded-lg border border-red-100 bg-red-50 px-4 py-3 text-sm text-red-700">{error}</div>}{loading ? <Loading text="加载执行指标..." /> : <><div className="grid gap-4 sm:grid-cols-2 xl:grid-cols-4"><Metric label="执行中" value={data?.running ?? '—'} hint="RUNNING 任务运行实例" /><Metric label="排队中" value={data?.queued ?? '—'} hint="PENDING 任务运行实例" /><Metric label="任务成功率" value={fmtPct(successRate)} tone={successRate != null && successRate < 0.9 ? 'text-amber-600' : 'text-emerald-600'} notConnected={successRate == null ? noTerminalRuns : null} hint="成功 / (成功 + 失败)" /><Metric label="执行失败率" value={fmtPct(errorRate)} tone={errorRate != null && errorRate > 0.05 ? 'text-red-600' : errorRate != null && errorRate > 0.01 ? 'text-amber-600' : 'text-emerald-600'} notConnected={errorRate == null ? noTerminalRuns : null} hint="失败 / (成功 + 失败)" /></div><div className="grid gap-4 md:grid-cols-2"><div className="rounded-xl border border-slate-200 bg-white p-5"><p className="text-sm font-medium text-slate-700">近 24 小时运行实例</p><p className="mt-3 text-3xl font-semibold text-slate-800">{data?.requestCount24h ?? '—'}</p><p className="mt-1 text-xs text-slate-400">近 24h 内创建的执行数</p></div><div className="rounded-xl border border-slate-200 bg-white p-5"><p className="mb-3 text-sm font-medium text-slate-700">依赖健康</p>{(data?.checks || []).length ? data.checks.map((check) => <div key={check.name} className="flex items-center justify-between border-b border-slate-100 py-2 last:border-0"><span className="text-sm text-slate-600">{check.name}</span><span className={`rounded-full px-2 py-1 text-xs ${check.status === 'UP' ? 'bg-emerald-50 text-emerald-700' : 'bg-slate-100 text-slate-500'}`}>{check.status || 'UNKNOWN'}</span></div>) : <p className="text-sm text-slate-400">暂无健康检查数据</p>}</div></div></>}</section>
}

export default MonitoringOverviewPage
